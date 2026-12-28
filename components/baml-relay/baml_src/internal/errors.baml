// Stable relay error contract. Callers branch on category and stage; provider
// text is diagnostic data, never a parser input.

class RelayModelError {
    category: RelayErrorCategory,
    stage: RelayErrorStage,
    model: string,
    provider: string?,
    status_code: int?,
    message: string,
    provider_error_type: string?,
    provider_error_code: string?,
    raw_error_type: string,
    raw_error_json: string?,
    raw_error_text: string,
    raw_body: string?,
    retry_after_ms: int?,

    implements ai.errors.Failure {
        function retry_safety(self) -> ai.errors.RetrySafety throws never {
            ai.errors.RetrySafety.Unsafe
        }
    }
}

function relay_model_error(
    category: RelayErrorCategory,
    stage: RelayErrorStage,
    model: string,
    message: string,
) -> RelayModelError {
    RelayModelError {
        category: category,
        stage: stage,
        model: model,
        provider: null,
        status_code: null,
        message: message,
        provider_error_type: null,
        provider_error_code: null,
        raw_error_type: "RelayModelError",
        raw_error_json: null,
        raw_error_text: message,
        raw_body: null,
        retry_after_ms: null,
    }
}

function relay_http_category(status: int?, fallback: RelayErrorCategory) -> RelayErrorCategory {
    if (status == 401 || status == 403) {
        RelayErrorCategory.Authentication
    } else {
        fallback
    }
}

class RelayProviderErrorFields {
    code: string?,
    type: string?,
}

class RelayProviderErrorEnvelope {
    error: RelayProviderErrorFields?,
}

function relay_context_overflow_detail(error: RelayModelError) -> bool {
    // Only machine-readable codes authorize a compaction retry.
    let envelope = baml.json.decode<RelayProviderErrorEnvelope>(error.raw_body ?? "null") catch_all (_e) {
        _ => null
    };
    let code = error.provider_error_code ?? envelope?.error?.code ?? envelope?.error?.type;
    code == "context_length_exceeded" || code == "context_window_exceeded"
}

function relay_normalize_model_error(
    error: unknown,
    model: string,
    stage: RelayErrorStage,
) -> RelayModelError {
    if let normalized: RelayModelError = error {
        return normalized;
    }
    // UnknownError is a runtime transport wrapper, not a persistence format.
    if let wrapped: baml.errors.UnknownError = error {
        let normalized = relay_normalize_model_error(wrapped.data, model, stage);
        normalized.raw_error_text = `${wrapped}`;
        return normalized;
    }
    let diagnostic = relay_model_error(RelayErrorCategory.Internal, stage, model, `${error}`);
    diagnostic.raw_error_text = `${error}`;
    diagnostic.raw_error_json
        = baml.json.stringify(error) catch_all (_e) {
            _ => null
        };
    match (error) {
        let e: ai.errors.InvalidRequest => {
            diagnostic.category
                = relay_http_category(e.status_code, RelayErrorCategory.InvalidRequest);
            diagnostic.provider = e.provider;
            diagnostic.status_code = e.status_code;
            diagnostic.message = e.detail;
            diagnostic.raw_body = e.raw_body;
            diagnostic.raw_error_type = "ai.errors.InvalidRequest";
        },
        let e: ai.errors.NetworkFailure => {
            diagnostic.category = RelayErrorCategory.Transport;
            diagnostic.provider = e.provider;
            diagnostic.status_code = e.status_code;
            diagnostic.message = e.detail;
            diagnostic.raw_body = e.raw_body;
            diagnostic.raw_error_type = "ai.errors.NetworkFailure";
        },
        let e: ai.errors.RateLimited => {
            diagnostic.category = RelayErrorCategory.RateLimit;
            diagnostic.provider = e.provider;
            diagnostic.status_code = e.status_code;
            diagnostic.retry_after_ms = e.retry_after_ms;
            diagnostic.raw_body = e.raw_body;
            diagnostic.raw_error_type = "ai.errors.RateLimited";
        },
        let e: ai.errors.ProviderError => {
            diagnostic.category = relay_http_category(e.status_code, RelayErrorCategory.Provider);
            diagnostic.provider = e.provider;
            diagnostic.status_code = e.status_code;
            diagnostic.message = e.message;
            diagnostic.provider_error_type = e.error_type;
            diagnostic.provider_error_code = e.error_code;
            diagnostic.raw_body = e.raw_body;
            diagnostic.raw_error_type = "ai.errors.ProviderError";
        },
        let e: ai.errors.InvalidResponse => {
            diagnostic.category = RelayErrorCategory.InvalidResponse;
            diagnostic.provider = e.provider;
            diagnostic.status_code = e.status_code;
            diagnostic.message = e.message;
            diagnostic.raw_body = e.raw_body;
            diagnostic.raw_error_type = "ai.errors.InvalidResponse";
        },
        let e: ai.errors.ParseFailed => {
            diagnostic.category = RelayErrorCategory.InvalidResponse;
            diagnostic.provider = e.provider;
            diagnostic.message = e.message ?? "Model output parsing failed";
            diagnostic.raw_body = e.raw_output;
            diagnostic.raw_error_type = "ai.errors.ParseFailed";
        },
        let _e: baml.errors.Timeout => {
            diagnostic.category = RelayErrorCategory.Timeout;
            diagnostic.raw_error_type = "baml.errors.Timeout";
        },
        let e: baml.errors.InvalidArgument => {
            diagnostic.category
                = if (stage == RelayErrorStage.Selection) {
                    RelayErrorCategory.Configuration
                } else {
                    RelayErrorCategory.InvalidRequest
                };
            diagnostic.message = e.message;
            diagnostic.raw_error_type = "baml.errors.InvalidArgument";
        },
        let e: baml.errors.Io => {
            diagnostic.category = RelayErrorCategory.Transport;
            diagnostic.message = e.message;
            diagnostic.raw_error_type = "baml.errors.Io";
        },
        let e: ai.errors.PromptRenderError => {
            diagnostic.category = RelayErrorCategory.InvalidRequest;
            diagnostic.message = e.message;
            diagnostic.raw_error_type = "ai.errors.PromptRenderError";
        },
        _ => {
            diagnostic.raw_error_type = reflect.Type.of_value(error).to_string();
        },
    };
    if (
        (
            diagnostic.status_code == 400
                || diagnostic.status_code == 413
                || diagnostic.status_code == 422
                || (
                    stage == RelayErrorStage.Stream
                        && diagnostic.category == RelayErrorCategory.Provider
                        && diagnostic.status_code == null
                )
        ) && relay_context_overflow_detail(diagnostic)
    ) {
        diagnostic.category = RelayErrorCategory.ContextOverflow;
    }
    diagnostic
}

function relay_error_from_model(error: RelayModelError) -> RelayError {
    RelayError {
        category: error.category,
        stage: error.stage,
        model: error.model,
        provider: error.provider,
        status_code: error.status_code,
        message: error.message,
        retryable: error.category == RelayErrorCategory.RateLimit
            || error.category == RelayErrorCategory.Transport
            || error.category == RelayErrorCategory.Timeout,
        diagnostic: error.raw_error_text,
    }
}

function relay_failure_result(request: RelayRequest, error: RelayModelError) -> RelayResult {
    RelayResult {
        ok: false,
        program: request.program,
        model: request.model.id,
        turn_json: null,
        output_json: null,
        usage: null,
        stop_reason: null,
        error: relay_error_from_model(error),
    }
}
