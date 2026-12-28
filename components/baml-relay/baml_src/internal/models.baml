// Built-in and custom provider selection. Credentials arrive per request; the
// relay never reads or writes tenant configuration.

function relay_timeout(program: RelayProgram?) -> ai.LlmTimeoutOptions {
    // Graph batches can exceed the interactive first-content deadline before any output arrives.
    let graph = program == RelayProgram.GraphExtractor || program == RelayProgram.GraphAuditor;
    ai.LlmTimeoutOptions {
        timeout: baml.time.Duration.from_seconds(600),
        connect_timeout: null,
        first_token_timeout: baml.time.Duration.from_seconds(if (graph) { 300 } else { 60 }),
        stream_token_timeout: null,
    }
}

function relay_codex_model_slugs() -> string[] {
    [
        "gpt-6.1-sol",
        "gpt-6-astra",
        "gpt-6-sol",
        "gpt-6-luna",
        "gpt-5.6-sol",
        "gpt-5.6-terra",
        "gpt-5.6-luna",
        "gpt-5.5",
    ]
}

function relay_is_codex_model(model: string) -> bool {
    model == "codex" || relay_codex_model_slugs().includes(model)
}

function relay_builtin_max_output_tokens(model: string) -> int {
    match (model) {
        "minimax" => 16384,
        "kimi" => 20000,
        "deepseek" => 20000,
        "opencode-go/deepseek-v4.1-flash" => 384000,
        _ if relay_is_codex_model(model) => 32768,
        _ => {
            throw baml.errors.InvalidArgument { message: "Unsupported builtin model" }
        },
    }
}

function relay_max_output_tokens(model: RelayModel) -> int {
    if let custom: int = model.max_output_tokens {
        if (custom <= 0) {
            throw baml.errors.InvalidArgument { message: "Model max_output_tokens must be positive" }
        }
        custom
    } else {
        relay_builtin_max_output_tokens(model.id)
    }
}

function relay_credential(value: string?, fallback: ai.Credential) -> ai.Credential {
    if let key: string = value {
        if (key.trim() == "") {
            throw baml.errors.InvalidArgument { message: "Model API key is empty" }
        }
        key
    } else {
        fallback
    }
}

function relay_reasoning_effort_options(model: string) -> string[] {
    if (model == "kimi" || model == "opencode-go/deepseek-v4.1-flash") {
        ["low", "high", "max"]
    } else {
        []
    }
}

function relay_resolved_reasoning_effort(model: RelayModel) -> string? {
    let options = relay_reasoning_effort_options(model.id);
    if let selected: string = model.reasoning_effort {
        if (options.length() > 0 && !options.includes(selected)) {
            throw baml.errors.InvalidArgument { message: "Unsupported reasoning effort" }
        }
        selected
    } else if (options.length() > 0) {
        "max"
    } else {
        null
    }
}

function relay_json_body(value: string?) -> baml.json.json? {
    if let raw: string = value {
        baml.json.parse(raw)
    } else {
        null
    }
}

function relay_builtin_client(model: RelayModel, timeout: ai.LlmTimeoutOptions) -> ai.stream.StreamingClient {
    let max_output = relay_max_output_tokens(model);
    match (model.id) {
        "minimax" => {
            openai.ChatClient.new(
                model = "MiniMax-M3",
                base_url = "https://api.minimaxi.com/v1",
                api_key = relay_credential(model.api_key, env.MINIMAX_API_KEY),
                max_tokens = max_output,
                timeout = timeout,
            )
        },
        "kimi" => {
            openai.ChatClient.new(
                model = "k3.1-pro",
                base_url = "https://api.kimi.com/coding/v1",
                api_key = relay_credential(model.api_key, env.KIMI_API_KEY),
                max_completion_tokens = max_output,
                timeout = timeout,
                replay_reasoning_content = true,
                request_body = baml.json.from(
                    {
                        "reasoning_effort": relay_resolved_reasoning_effort(model),
                        "thinking": { "type": "enabled", "keep": "all" },
                    },
                ),
            )
        },
        "deepseek" => {
            openai.ChatClient.new(
                model = "deepseek-flash",
                base_url = "https://api.deepseek.com",
                api_key = relay_credential(model.api_key, env.DEEPSEEK_API_KEY),
                max_tokens = max_output,
                timeout = timeout,
                replay_reasoning_content = true,
                request_body = baml.json.from({ "thinking": { "type": "enabled" } }),
            )
        },
        "opencode-go/deepseek-v4.1-flash" => {
            openai.ChatClient.new(
                model = "deepseek-v4.1-flash",
                base_url = "https://opencode.ai/inference/go/openai/v1",
                api_key = relay_credential(model.api_key, env.OPENCODE_GO_API_KEY),
                max_tokens = max_output,
                timeout = timeout,
                replay_reasoning_content = true,
                request_body = baml.json.from(
                    { "reasoning_effort": relay_resolved_reasoning_effort(model) ?? "max" },
                ),
                headers = { "User-Agent": "my-agent/1.0" },
            )
        },
        _ if relay_is_codex_model(model.id) => relay_codex_client(model, timeout),
        _ => {
            throw baml.errors.InvalidArgument { message: "Unsupported builtin model" }
        },
    }
}

function relay_codex_client(model: RelayModel, timeout: ai.LlmTimeoutOptions) -> openai.ResponsesClient {
    let token = relay_required(model.codex_access_token ?? model.api_key, "Codex access token is required");
    let account = model.codex_account_id ?? "";
    openai.ResponsesClient.new(
        model = if (model.id == "codex") {
            model.model ?? "gpt-5.5"
        } else {
            model.id
        },
        base_url = "https://chatgpt.com/backend-api/codex",
        api_key = token,
        timeout = timeout,
        reasoning_effort = model.reasoning_effort ?? "xhigh",
        max_output_tokens = relay_max_output_tokens(model),
        store = false,
        headers = {
            "ChatGPT-Account-ID": account,
            "Originator": "codex_cli_rs",
            "User-Agent": "codex_cli_rs/private-provider",
            "Accept": "text/event-stream",
            "Content-Type": "application/json",
        },
    )
}

function relay_custom_client(model: RelayModel, timeout: ai.LlmTimeoutOptions) -> ai.stream.StreamingClient {
    let protocol = relay_required(model.protocol, "Custom model protocol is required");
    let base_url = relay_required(model.base_url, "Custom model base_url is required");
    let slug = relay_required(model.model, "Custom model slug is required");
    let key = relay_required(model.api_key, "Custom model api_key is required");
    let body = relay_json_body(model.request_body);
    let max_output = relay_max_output_tokens(model);
    match (protocol) {
        RelayModelProtocol.OpenAIChatCompletions => {
            openai.ChatClient.new(
                model = slug,
                base_url = base_url,
                api_key = key,
                max_tokens = max_output,
                timeout = timeout,
                replay_reasoning_content = model.reasoning_replay ?? false,
                headers = model.headers,
                request_body = body,
            )
        },
        RelayModelProtocol.OpenAIResponses => {
            openai.ResponsesClient.new(
                model = slug,
                base_url = base_url,
                api_key = key,
                timeout = timeout,
                max_output_tokens = max_output,
                headers = model.headers,
                request_body = body,
            )
        },
        RelayModelProtocol.AnthropicMessages => {
            anthropic.Client.new(
                model = slug,
                base_url = base_url,
                api_key = key,
                max_tokens = max_output,
                timeout = timeout,
                headers = model.headers,
                request_body = body,
            )
        },
    }
}

function relay_validate_fixture(fixture: RelayFixture?) -> void {
    if (fixture == null) {
        return;
    }
    if (fixture.text_length != null) {
        let length = fixture.text_length ?? 0;
        if (length <= 0 || length > 1000000) {
            throw baml.errors.InvalidArgument {
                message: "Fixture text_length must be between 1 and 1000000"
            }
        }
    }
    if (fixture.chunk_size != null && (fixture.chunk_size ?? 0) <= 0) {
        throw baml.errors.InvalidArgument { message: "Fixture chunk_size must be positive" }
    }
    if (fixture.failures != null && (fixture.failures ?? 0) < 0) {
        throw baml.errors.InvalidArgument { message: "Fixture failures must not be negative" }
    }
    return;
}

function relay_validate_model(model: RelayModel) -> void {
    if (model.id.trim() == "") {
        throw baml.errors.InvalidArgument { message: "Model id is required" }
    }
    if (model.api_key != null && (model.api_key ?? "").trim() == "") {
        throw baml.errors.InvalidArgument { message: "Model API key is empty" }
    }
    if (model.kind == RelayModelKind.Builtin) {
        let _ = relay_builtin_max_output_tokens(model.id);
        let _ = relay_max_output_tokens(model);
        let _ = relay_resolved_reasoning_effort(model);
        if (relay_is_codex_model(model.id)) {
            if ((model.codex_access_token ?? model.api_key ?? "").trim() == "") {
                throw baml.errors.InvalidArgument { message: "Codex access token is required" }
            }
            if ((model.codex_account_id ?? "").trim() == "") {
                throw baml.errors.InvalidArgument { message: "Codex account id is required" }
            }
        }
        return;
    }
    if (model.kind == RelayModelKind.Fixture) {
        relay_validate_fixture(model.fixture);
        return;
    }
    let protocol = relay_required(model.protocol, "Custom model protocol is required");
    let url = (model.base_url ?? "").trim();
    if (
        !(url.starts_with("https://") || url.starts_with("http://"))
            || url.includes("?")
            || url.includes("#")
    ) {
        throw baml.errors.InvalidArgument { message: "Invalid custom provider base URL" }
    }
    if ((model.model ?? "").trim() == "") {
        throw baml.errors.InvalidArgument { message: "Custom model slug is required" }
    }
    if ((model.api_key ?? "").trim() == "") {
        throw baml.errors.InvalidArgument { message: "Custom model API key is required" }
    }
    if (model.max_output_tokens == null || (model.max_output_tokens ?? 0) <= 0) {
        throw baml.errors.InvalidArgument { message: "Custom model max_output_tokens is required" }
    }
    if (protocol != RelayModelProtocol.OpenAIChatCompletions && (model.reasoning_replay ?? false)) {
        throw baml.errors.InvalidArgument { message: "Reasoning replay requires Chat Completions" }
    }
    return;
}

function relay_client(model: RelayModel, program: RelayProgram? = null) -> ai.stream.StreamingClient {
    relay_validate_model(model);
    let timeout = relay_timeout(program);
    match (model.kind) {
        RelayModelKind.Builtin => relay_builtin_client(model, timeout),
        RelayModelKind.Custom => relay_custom_client(model, timeout),
        RelayModelKind.Fixture => relay_fixture_client(model),
    }
}
