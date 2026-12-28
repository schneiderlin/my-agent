// Internal dispatch and the stable result envelope. Public callers go through
// interface.baml; these functions catch provider failures and turn them into
// RelayResult values.

function relay_invoke_program(request: RelayRequest) -> RelayResult {
    match (request.program) {
        RelayProgram.AgentTurn => relay_agent_turn(request),
        // The graph programs are one agent turn: the caller owns their loop.
        RelayProgram.GraphExtractor => relay_agent_turn(request),
        RelayProgram.GraphAuditor => relay_agent_turn(request),
        RelayProgram.CompactionSummary => relay_compaction(request),
        RelayProgram.ThreadTitle => relay_thread_title(request),
    }
}

function relay_invoke_checked(request: RelayRequest) -> RelayResult {
    relay_validate_request(request) catch_all (e) {
        _ => {
            throw relay_normalize_model_error(
                e,
                request.model.id,
                RelayErrorStage.Selection,
            )
        }
    };
    relay_invoke_program(request)
}

function relay_execute(request: RelayRequest) -> RelayResult {
    relay_invoke_checked(request) catch_all (e) {
        _ => {
            let error = relay_normalize_model_error(e, request.model.id, RelayErrorStage.Invoke);
            relay_failure_result(request, error)
        }
    }
}

function relay_invoke_stream_program(
    request: RelayRequest,
    on_event: (RelayStreamEvent) -> null throws never,
) -> RelayResult {
    match (request.program) {
        RelayProgram.AgentTurn => relay_agent_turn_stream(request, on_event),
        RelayProgram.GraphExtractor => relay_agent_turn_stream(request, on_event),
        RelayProgram.GraphAuditor => relay_agent_turn_stream(request, on_event),
        RelayProgram.CompactionSummary => {
            let result = relay_compaction(request);
            on_event(
                RelayStreamEvent {
                    kind: RelayStreamEventKind.Done,
                    text: null,
                    reasoning: null,
                    tool_use: null,
                    usage: result.usage,
                    stop_reason: result.stop_reason,
                    error: null,
                },
            );
            result
        },
        RelayProgram.ThreadTitle => {
            let result = relay_thread_title(request);
            on_event(
                RelayStreamEvent {
                    kind: RelayStreamEventKind.Done,
                    text: null,
                    reasoning: null,
                    tool_use: null,
                    usage: result.usage,
                    stop_reason: result.stop_reason,
                    error: null,
                },
            );
            result
        },
    }
}

function relay_invoke_stream_checked(
    request: RelayRequest,
    on_event: (RelayStreamEvent) -> null throws never,
) -> RelayResult {
    relay_validate_request(request) catch_all (e) {
        _ => {
            throw relay_normalize_model_error(
                e,
                request.model.id,
                RelayErrorStage.Selection,
            )
        }
    };
    relay_invoke_stream_program(request, on_event)
}

function relay_execute_stream(
    request: RelayRequest,
    on_event: (RelayStreamEvent) -> null throws never,
) -> RelayResult {
    relay_invoke_stream_checked(request, on_event) catch_all (e) {
        _ => {
            let error = relay_normalize_model_error(e, request.model.id, RelayErrorStage.Stream);
            let result = relay_failure_result(request, error);
            on_event(
                RelayStreamEvent {
                    kind: RelayStreamEventKind.Error,
                    text: null,
                    reasoning: null,
                    tool_use: null,
                    usage: null,
                    stop_reason: null,
                    error: result.error,
                },
            );
            result
        }
    }
}
