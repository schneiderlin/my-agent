// Cross-cutting relay helpers: validation, trace, tools, and result shaping.

function relay_required<T>(value: T?, message: string) -> T {
    if let present: T = value {
        present
    } else {
        throw baml.errors.InvalidArgument { message: message }
    }
}

function relay_trace_options(request: RelayRequest) -> trace.Options {
    trace.context(
        metadata = {
            "tenant_id": request.tenant_id,
            "request_id": request.request_id,
            "program": request.program.to_string(),
        },
    )
}

function relay_validate_agent_turn(request: RelayRequest, program: string) -> void {
    let input = relay_required(
        request.agent_turn,
        `${program} input is required`,
    );
    if (input.prompt.trim() == "") {
        throw baml.errors.InvalidArgument { message: `${program} prompt is required` }
    }
    let names: string[] = [];
    for (let tool in input.tools) {
        if (tool.name.trim() == "") {
            throw baml.errors.InvalidArgument { message: "Tool name is required" }
        }
        if (names.includes(tool.name)) {
            throw baml.errors.InvalidArgument { message: `Duplicate tool name: ${tool.name}` }
        }
        names.push(tool.name);
    }
    return;
}

function relay_validate_request(request: RelayRequest) -> void {
    if (request.tenant_id.trim() == "") {
        throw baml.errors.InvalidArgument { message: "tenant_id is required" }
    }
    if (request.request_id.trim() == "") {
        throw baml.errors.InvalidArgument { message: "request_id is required" }
    }
    relay_validate_model(request.model);
    match (request.program) {
        // The graph programs carry the same input and the same rules: a prompt
        // and uniquely named tools, one turn at a time.
        RelayProgram.AgentTurn => relay_validate_agent_turn(request, "AgentTurn"),
        RelayProgram.GraphExtractor => relay_validate_agent_turn(request, "GraphExtractor"),
        RelayProgram.GraphAuditor => relay_validate_agent_turn(request, "GraphAuditor"),
        RelayProgram.CompactionSummary => {
            let input = relay_required(request.compaction, "CompactionSummary input is required");
            if (input.covered.length() == 0) {
                throw baml.errors.InvalidArgument { message: "Compaction covered evidence is required" }
            }
        },
        RelayProgram.ThreadTitle => {
            let input = relay_required(request.title, "ThreadTitle input is required");
            if (input.conversation.trim() == "") {
                throw baml.errors.InvalidArgument { message: "ThreadTitle conversation is required" }
            }
        },
    };
    return;
}

function relay_toolbox(tools: RelayTool[]) -> ai.tools.Toolbox {
    ai.tools.Toolbox.new(
        tools.map((tool) -> {
            ai.tools.Tool {
                name: tool.name,
                description: tool.description,
                input_schema: tool.input_schema,
                handler: null,
                raw_handler: null,
                on_error: null,
            }
        }),
    )
}

function relay_usage(usage: ai.events.Usage?) -> RelayUsage? {
    if let u: ai.events.Usage = usage {
        RelayUsage {
            input_tokens: u.input_tokens,
            output_tokens: u.output_tokens,
            cached_input_tokens: u.cached_input_tokens,
            cache_write_input_tokens: u.cache_write_input_tokens,
            uncached_input_tokens: u.uncached_input_tokens,
            reasoning_tokens: u.reasoning_tokens,
        }
    } else {
        null
    }
}

function relay_model_text(turn: ai.ModelTurn) -> string {
    let parts: string[] = [];
    for (let block in turn.content) {
        if let text: ai.content.Text = block {
            parts.push(text.text);
        }
    }
    parts.join("")
}

function relay_safe_turn(turn: ai.ModelTurn) -> ai.ModelTurn {
    // Raw LLMCall records can contain authorization headers. They remain in
    // BAML trace diagnostics, never in the returned turn.
    ai.ModelTurn { ...turn, calls: [], child_turns: [] }
}

function relay_turn_usage(turn: ai.ModelTurn) -> RelayUsage? {
    let calls = turn.all_calls();
    relay_usage(calls.at(calls.length() - 1)?.usage)
}

function relay_success_turn(request: RelayRequest, turn: ai.ModelTurn) -> RelayResult {
    RelayResult {
        ok: true,
        program: request.program,
        model: request.model.id,
        turn_json: baml.json.stringify(relay_safe_turn(turn)),
        output_json: null,
        usage: relay_turn_usage(turn),
        stop_reason: turn.stop_reason.to_string(),
        error: null,
    }
}
