// Transport-free relay contract. The relay owns model execution only; the
// caller keeps the agent loop, tools, Thread state and delivery.
//
// Every request carries an opaque tenant_id. It is written to BAML trace
// metadata so `baml query` can aggregate token usage per tenant; it is not an
// authentication or isolation boundary.

enum RelayProgram {
    // One agent turn: a prompt, the journal so far, and the tool declarations.
    // Every program below that needs tools reuses this input shape.
    AgentTurn,
    // Knowledge-graph extraction. Identical to AgentTurn at the transport level;
    // the distinct identity exists so a trace, a token budget or a future
    // program-specific limit can tell an extractor run apart from a Thread turn.
    // The multi-turn tool loop stays with the caller, exactly as for AgentTurn.
    GraphExtractor,
    // Knowledge-graph auditing: the same one-turn transport, reading the graph
    // through read-only tools instead of teaching prose.
    GraphAuditor,
    CompactionSummary,
    ThreadTitle,
}

enum RelayModelKind {
    Builtin,
    Custom,
    Fixture,
}

enum RelayFixtureMode {
    Fixed,
    Random,
}

enum RelayModelProtocol {
    OpenAIChatCompletions,
    OpenAIResponses,
    AnthropicMessages,
}

class RelayFixture {
    mode: RelayFixtureMode?,
    // Fixed mode: exact text. Random mode: ignored.
    text: string?,
    reasoning: string?,
    // Random mode output length, in characters.
    text_length: int?,
    // Deterministic random mode when set.
    seed: int?,
    // Simulated provider usage. output_tokens defaults to text length.
    input_tokens: int?,
    output_tokens: int?,
    reasoning_tokens: int?,
    // Optional fixture tool call.
    tool_name: string?,
    tool_args_json: string?,
    // Streaming chunk size in characters.
    chunk_size: int?,
    // Fail this many initial attempts with a retryable NetworkFailure.
    failures: int?,
    failure_message: string?,
}

enum RelayErrorCategory {
    Authentication,
    Configuration,
    RateLimit,
    Transport,
    InvalidRequest,
    ContextOverflow,
    InvalidResponse,
    Provider,
    Timeout,
    Internal,
}

enum RelayErrorStage {
    Selection,
    Render,
    Invoke,
    Stream,
}

enum RelayStreamEventKind {
    TextDelta,
    ReasoningDelta,
    ToolUseDone,
    Usage,
    Done,
    Error,
}

class RelayModel {
    // Built-in id (`kimi`, `minimax`, `deepseek`, `opencode-go/...`, Codex slug)
    // or an opaque custom model id. This is intentionally open-ended.
    id: string,
    kind: RelayModelKind,
    // Per-request credential. Built-ins fall back to their provider env var;
    // custom models require it.
    api_key: string?,
    reasoning_effort: string?,

    // Custom provider fields. The caller freezes these values in its Thread
    // snapshot; the relay stores no tenant configuration.
    protocol: RelayModelProtocol?,
    base_url: string?,
    model: string?,
    max_output_tokens: int?,
    reasoning_replay: bool?,
    headers: map<string, string>?,
    request_body: string?,

    // Codex access is server-refreshed. The relay only uses the current token.
    codex_account_id: string?,
    codex_access_token: string?,

    // Fixture behavior for RelayModelKind.Fixture. Null uses defaults.
    fixture: RelayFixture?,
}

class RelayTool {
    name: string,
    description: string,
    input_schema: map<string, unknown>,
}

class RelayAgentTurnInput {
    // The caller's frozen system prompt. Prompt composition stays outside the
    // relay; the relay only renders it for the selected provider.
    prompt: string,
    journal: ai.Journal,
    tools: RelayTool[],
}

class RelayCompactionSummary {
    goal: string,
    constraints_and_preferences: string[],
    progress: string[],
    outstanding_work_and_blockers: string[],
    key_decisions: string[],
    next_steps: string[],
    critical_context: string[],
    read_files: string[],
    modified_files: string[],
    kernel_state_notes: string[],
    rlm_notes: string[],
}

class RelayCompactionInput {
    // Already-rendered previous summary JSON, or null on the first compaction.
    previous_json: string?,
    covered: string[],
    retained: string[],
    instructions: string?,
}

class RelayTitleInput {
    conversation: string,
}

class RelayRequest {
    tenant_id: string,
    request_id: string,
    program: RelayProgram,
    model: RelayModel,
    agent_turn: RelayAgentTurnInput?,
    compaction: RelayCompactionInput?,
    title: RelayTitleInput?,
}

class RelayUsage {
    input_tokens: int?,
    output_tokens: int?,
    cached_input_tokens: int?,
    cache_write_input_tokens: int?,
    uncached_input_tokens: int?,
    reasoning_tokens: int?,
}

class RelayError {
    category: RelayErrorCategory,
    stage: RelayErrorStage,
    model: string,
    provider: string?,
    status_code: int?,
    message: string,
    retryable: bool,
    diagnostic: string?,
}

class RelayResult {
    ok: bool,
    program: RelayProgram,
    model: string,
    // Authoritative final turn for AgentTurn.
    turn_json: string?,
    // Parsed typed output for CompactionSummary and ThreadTitle.
    output_json: string?,
    usage: RelayUsage?,
    stop_reason: string?,
    error: RelayError?,
}

class RelayStreamEvent {
    kind: RelayStreamEventKind,
    text: string?,
    reasoning: string?,
    // Complete model-proposed call; execution belongs to the caller.
    tool_use: ai.content.ToolUse?,
    usage: RelayUsage?,
    stop_reason: string?,
    error: RelayError?,
}

// ---------------------------------------------------------------------------
// Public relay surface. Keep every entry point here; implementation lives under
// internal/ and tests under tests/.
// ---------------------------------------------------------------------------

function relay_invoke(request: RelayRequest) -> RelayResult {
    relay_execute(request)
}

function relay_invoke_stream(
    request: RelayRequest,
    on_event: (RelayStreamEvent) -> null throws never,
) -> RelayResult {
    relay_execute_stream(request, on_event)
}

// JSON wrappers keep a future Clojure/Jolt client free of generated BAML types.
function relay_invoke_json(request_json: string) -> string {
    let request = baml.json.decode<RelayRequest>(request_json);
    baml.json.stringify(relay_invoke(request))
}

function relay_invoke_stream_json(
    request_json: string,
    on_event: (string) -> null throws never,
) -> string {
    let request = baml.json.decode<RelayRequest>(request_json);
    baml.json.stringify(
        relay_invoke_stream(request, (event) -> {
            let encoded = baml.json.stringify(event) catch_all (_e) {
                _ => `{"kind":"error"}`
            };
            on_event(encoded)
        }),
    )
}
