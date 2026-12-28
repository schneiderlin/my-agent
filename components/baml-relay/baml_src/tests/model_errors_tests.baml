// Context overflow requires a structured provider code, never message matching.
test "context overflow uses machine readable codes only" {
    let error = relay_model_error(
        RelayErrorCategory.InvalidRequest,
        RelayErrorStage.Invoke,
        "custom",
        "prompt is too long context_length_exceeded",
    );
    assert.is_true(!relay_context_overflow_detail(error));
    error.raw_body = `{"error":{"message":"context_length_exceeded"}}`;
    assert.is_true(!relay_context_overflow_detail(error));
    error.raw_body = `{"error":{"code":"context_length_exceeded"}}`;
    assert.is_true(relay_context_overflow_detail(error));
    error.raw_body = "not JSON";
    assert.is_true(!relay_context_overflow_detail(error));
    error.provider_error_code = "context_window_exceeded";
    assert.is_true(relay_context_overflow_detail(error))
}

test "statusless stream overflow uses the provider error code" {
    let error = ai.errors.ProviderError {
        provider: "openai",
        message: "Your input exceeds the context window of this model.",
        error_type: "invalid_request_error",
        error_code: "context_length_exceeded",
        raw_body: null,
        status_code: null,
    };
    let overflow = relay_normalize_model_error(error, "custom", RelayErrorStage.Stream);
    assert.equal(overflow.category, RelayErrorCategory.ContextOverflow);
    assert.equal(overflow.status_code, null);
    error.status_code = 401;
    assert.equal(
        relay_normalize_model_error(error, "custom", RelayErrorStage.Stream).category,
        RelayErrorCategory.Authentication,
    );
    error.status_code = null;
    error.error_code = null;
    assert.equal(
        relay_normalize_model_error(error, "custom", RelayErrorStage.Stream).category,
        RelayErrorCategory.Provider,
    )
}
