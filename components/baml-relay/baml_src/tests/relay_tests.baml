function relay_test_model() -> RelayModel {
    RelayModel {
        id: "kimi",
        kind: RelayModelKind.Builtin,
        api_key: "test-key",
        reasoning_effort: "max",
        protocol: null,
        base_url: null,
        model: null,
        max_output_tokens: null,
        reasoning_replay: null,
        headers: null,
        request_body: null,
        codex_account_id: null,
        codex_access_token: null,
    }
}

function relay_test_custom_model(max_output_tokens: int?) -> RelayModel {
    RelayModel {
        id: "custom-1",
        kind: RelayModelKind.Custom,
        api_key: "custom-key",
        reasoning_effort: null,
        protocol: RelayModelProtocol.OpenAIChatCompletions,
        base_url: "https://example.com/v1",
        model: "custom-slug",
        max_output_tokens: max_output_tokens,
        reasoning_replay: false,
        headers: null,
        request_body: null,
        codex_account_id: null,
        codex_access_token: null,
    }
}

function relay_test_request() -> RelayRequest {
    RelayRequest {
        tenant_id: "tenant-1",
        request_id: "request-1",
        program: RelayProgram.AgentTurn,
        model: relay_test_model(),
        agent_turn: RelayAgentTurnInput {
            prompt: "You are a test agent.",
            journal: ai.Journal { log: [] },
            tools: [
                RelayTool {
                    name: "read",
                    description: "Read a file",
                    input_schema: { "type": "object", "properties": {} },
                },
            ],
        },
        compaction: null,
        title: null,
    }
}

function relay_validation_fails(model: RelayModel) -> bool {
    let failed = {
        relay_validate_model(model);
        false
    } catch_all (_e) {
        _ => true
    };
    failed
}

class RelayTestResponsesText {
    text: string,
}

class RelayTestResponsesMessage {
    role: string,
    content: RelayTestResponsesText[],
}

class RelayTestResponsesBody {
    instructions: string?,
    input: RelayTestResponsesMessage[],
}

test "builtin budgets are explicit" {
    assert.equal(relay_builtin_max_output_tokens("minimax"), 16384);
    assert.equal(relay_builtin_max_output_tokens("kimi"), 20000);
    assert.equal(relay_builtin_max_output_tokens("deepseek"), 20000);
    assert.equal(relay_builtin_max_output_tokens("opencode-go/deepseek-v4.1-flash"), 384000);
    assert.equal(relay_builtin_max_output_tokens("gpt-5.5"), 32768)
}

test "custom model requires an explicit output budget" {
    assert.is_true(relay_validation_fails(relay_test_custom_model(null)));
    assert.is_true(!relay_validation_fails(relay_test_custom_model(4096)));
    assert.equal(relay_max_output_tokens(relay_test_custom_model(4096)), 4096)
}

test "custom model requires key, protocol and slug" {
    let missing_key = relay_test_custom_model(4096);
    missing_key.api_key = null;
    assert.is_true(relay_validation_fails(missing_key));

    let missing_protocol = relay_test_custom_model(4096);
    missing_protocol.protocol = null;
    assert.is_true(relay_validation_fails(missing_protocol));

    let missing_slug = relay_test_custom_model(4096);
    missing_slug.model = null;
    assert.is_true(relay_validation_fails(missing_slug))
}

test "relay request round trips through json" {
    let request = relay_test_request();
    let decoded = baml.json.decode<RelayRequest>(baml.json.stringify(request));
    assert.equal(decoded.tenant_id, "tenant-1");
    assert.equal(decoded.request_id, "request-1");
    assert.equal(decoded.program, RelayProgram.AgentTurn);
    assert.equal(decoded.agent_turn?.prompt, "You are a test agent.");
    assert.equal(decoded.agent_turn?.journal.log.length(), 0);
    assert.equal(decoded.agent_turn?.tools.at(0)?.name, "read")
}

test "compaction sends history as user input, not instructions" {
    let evidence = ["PREVIOUS_SUMMARY_MARKER", "COVERED_HISTORY_MARKER", "RETAINED_HISTORY_MARKER"];
    let request = RelayCompaction@spec(evidence[0], evidence[1], evidence[2], "SUMMARY_RULE_MARKER")
        .build_request(client = openai.ResponsesClient.new(api_key = "test-key"));
    let body = baml.json.decode<RelayTestResponsesBody>(request.body);
    assert.equal(
        body.input.map((message) -> {
            message.role
        }),
        ["system", "user"],
    );
    let system = (body.instructions ?? "")
        + body.input[0]
            .content.map((part) -> {
                part.text
            })
            .join("\n");
    let user = body.input[1]
        .content.map((part) -> {
            part.text
        })
        .join("\n");
    assert.contains(system, "SUMMARY_RULE_MARKER");
    for (let marker in evidence) {
        assert.is_true(!system.includes(marker));
        assert.contains(user, marker);
    }
}

test "relay tools become renderable tools" {
    let request = relay_test_request();
    let toolbox = relay_toolbox(request.agent_turn?.tools ?? []);
    assert.equal(toolbox.entries.length(), 1);
    assert.equal(toolbox.entries.at(0)?.name, "read");
    assert.is_true(toolbox.entries.at(0)?.handler == null)
}

test "invalid arguments map to configuration during selection" {
    let error = relay_normalize_model_error(baml.errors.InvalidArgument { message: "bad model" }, "kimi", RelayErrorStage.Selection);
    assert.equal(error.category, RelayErrorCategory.Configuration);
    assert.is_true(!relay_error_from_model(error).retryable)
}

test "builtin and custom clients construct without network" {
    let builtin = relay_client(relay_test_model());
    assert.is_true(builtin.requested_model().length() > 0);
    let custom = relay_client(relay_test_custom_model(4096));
    assert.is_true(custom.requested_model().length() > 0)
}

test "relay_invoke projects validation failure into a result" {
    let request = relay_test_request();
    request.agent_turn = null;
    let result = relay_invoke(request);
    assert.is_true(!result.ok);
    assert.equal(result.error?.category, RelayErrorCategory.Configuration);
    assert.is_true(!(result.error?.retryable ?? true))
}

test "relay_invoke_stream emits one error event on validation failure" {
    let request = relay_test_request();
    request.model.api_key = "";
    let events: RelayStreamEvent[] = [];
    let result = relay_invoke_stream(request, (event) -> {
        events.push(event);
        null
    });
    assert.is_true(!result.ok);
    assert.equal(events.length(), 1);
    assert.equal(events.at(0)?.kind, RelayStreamEventKind.Error);
    assert.equal(events.at(0)?.error?.category, RelayErrorCategory.Configuration)
}

test "json wrapper returns a stable result envelope" {
    let request = relay_test_request();
    request.agent_turn = null;
    let result = baml.json.decode<RelayResult>(relay_invoke_json(baml.json.stringify(request)));
    assert.is_true(!result.ok);
    assert.equal(result.error?.category, RelayErrorCategory.Configuration)
}

test "stream json wrapper forwards json events" {
    let request = relay_test_request();
    request.agent_turn = null;
    let events: string[] = [];
    let result = baml.json.decode<RelayResult>(
        relay_invoke_stream_json(baml.json.stringify(request), (event) -> {
            events.push(event);
            null
        }),
    );
    assert.is_true(!result.ok);
    assert.equal(events.length(), 1);
    assert.equal(
        baml.json.decode<RelayStreamEvent>(events.at(0) ?? "{}").kind,
        RelayStreamEventKind.Error,
    )
}

function relay_trace_tenant_probe() -> string {
    match (trace.current_context().metadata["tenant_id"]) {
        let text: string => text,
        _ => "",
    }
}

function relay_trace_program_probe() -> string {
    match (trace.current_context().metadata["program"]) {
        let text: string => text,
        _ => "",
    }
}

test "trace metadata carries tenant and program" {
    let request = relay_test_request();
    let tenant = relay_trace_tenant_probe($trace = relay_trace_options(request));
    let program = relay_trace_program_probe($trace = relay_trace_options(request));
    assert.equal(tenant, "tenant-1");
    assert.equal(program, "AgentTurn")
}

class RelayTraceClient {
    implements ai.Client {
        function provider(self) -> string { "test" }
        function requested_model(self) -> string { "trace-client" }

        function render(self, input: ai.ModelTurnInput) -> baml.http.Request {
            baml.sys.panic("RelayTraceClient does not render")
        }

        function invoke(self, input: ai.ModelTurnInput) -> ai.ModelTurn {
            let tenant = match (trace.current_context().metadata["tenant_id"]) {
                let text: string => text,
                _ => "",
            };
            assert.equal(tenant, "tenant-1");
            ai.ModelTurn {
                parsed_output: null,
                content: [],
                stop_reason: ai.content.StopReason.Complete,
                calls: [],
                child_turns: [],
            }
        }
    }
}

test "trace context survives the retry wrapper" {
    let request = relay_test_request();
    let turn = relay_retry_client(RelayTraceClient {}).invoke(
        relay_agent_turn_input(request),
        $trace = relay_trace_options(request),
    );
    assert.equal(turn.stop_reason, ai.content.StopReason.Complete)
}

test "journal events round trip through json" {
    let request = relay_test_request();
    let input = relay_required(request.agent_turn, "missing agent turn");
    input.journal
        = ai.Journal {
            log: [
                ai.events.UserMessage.of(["hello"]),
                ai.events.AssistantMessage {
                    content: [ai.content.Text { text: "hi" }],
                    requested_model: "test-client",
                },
                ai.events.ToolRequested { id: "call-1", name: "read", args: { "filePath": "x" } },
                ai.events.ToolCompleted {
                    id: "call-1",
                    content: [ai.content.Text { text: "contents" }],
                },
            ],
        };
    let decoded = baml.json.decode<RelayRequest>(baml.json.stringify(request));
    assert.equal(decoded.agent_turn?.journal.log.length(), 4)
}

test "enum json uses raw names" {
    assert.equal(baml.json.stringify(RelayModelKind.Builtin), "\"Builtin\"");
    assert.equal(baml.json.stringify(RelayModelKind.Custom), "\"Custom\"");
    assert.equal(baml.json.stringify(RelayModelProtocol.OpenAIResponses), "\"OpenAIResponses\"");
    assert.equal(baml.json.stringify(RelayStreamEventKind.Error), "\"Error\"")
}

function relay_test_fixture_model() -> RelayModel {
    RelayModel {
        id: "fixture-1",
        kind: RelayModelKind.Fixture,
        api_key: null,
        reasoning_effort: null,
        protocol: null,
        base_url: null,
        model: null,
        max_output_tokens: null,
        reasoning_replay: null,
        headers: null,
        request_body: null,
        codex_account_id: null,
        codex_access_token: null,
        fixture: RelayFixture {
            mode: RelayFixtureMode.Fixed,
            text: "hello from fixture",
            reasoning: "fixture reasoning",
            text_length: null,
            seed: null,
            input_tokens: 11,
            output_tokens: 7,
            reasoning_tokens: 3,
            tool_name: null,
            tool_args_json: null,
            chunk_size: 4,
            failures: null,
            failure_message: null,
        },
    }
}

test "fixture model returns a fixed turn without a provider" {
    let request = relay_test_request();
    request.model = relay_test_fixture_model();
    let result = relay_invoke(request);
    assert.is_true(result.ok);
    assert.equal(result.usage?.input_tokens, 11);
    assert.equal(result.usage?.output_tokens, 7);
    assert.equal(result.usage?.reasoning_tokens, 3);
    let turn = baml.json.decode<ai.ModelTurn>(result.turn_json ?? "{}");
    assert.equal(turn.terminal_text(), "hello from fixture");
    assert.equal(turn.content.length(), 2)
}

test "fixture model streams fixed chunks" {
    let request = relay_test_request();
    request.model = relay_test_fixture_model();
    let fixture = relay_required(request.model.fixture, "fixture");
    fixture.tool_name = "read_file";
    fixture.tool_args_json = `{"path":"src/main.clj"}`;
    let events: RelayStreamEvent[] = [];
    let result = relay_invoke_stream(request, (event) -> {
        events.push(event);
        null
    });
    assert.is_true(result.ok);
    let text = events
        .filter((event) -> {
            event.kind == RelayStreamEventKind.TextDelta
        })
        .map((event) -> {
            event.text ?? ""
        })
        .join("");
    assert.equal(text, "hello from fixture");
    let tools = events.filter((event) -> {
        event.kind == RelayStreamEventKind.ToolUseDone
    });
    assert.equal(tools.length(), 1);
    let tool = relay_required(tools.at(0)?.tool_use, "complete tool call");
    assert.equal(tool.name, "read_file");
    assert.equal(tool.args, { "path": "src/main.clj" });
    assert.equal(result.usage?.input_tokens, 11)
}

test "fixture random mode is deterministic with a seed" {
    let request = relay_test_request();
    let model = relay_test_fixture_model();
    let fixture = relay_required(model.fixture, "fixture");
    fixture.mode = RelayFixtureMode.Random;
    fixture.text = null;
    fixture.text_length = 32;
    fixture.seed = 42;
    request.model = model;
    let first = relay_invoke(request);
    let second = relay_invoke(request);
    assert.is_true(first.ok);
    assert.is_true(second.ok);
    assert.equal(first.turn_json, second.turn_json)
}

test "fixture tool calls appear in the final turn" {
    let request = relay_test_request();
    let model = relay_test_fixture_model();
    let fixture = relay_required(model.fixture, "fixture");
    fixture.tool_name = "read";
    fixture.tool_args_json = "{\"path\":\"x\"}";
    request.model = model;
    let result = relay_invoke(request);
    assert.is_true(result.ok);
    let turn = baml.json.decode<ai.ModelTurn>(result.turn_json ?? "{}");
    assert.equal(turn.tool_uses().length(), 1);
    assert.equal(turn.tool_uses().at(0)?.name, "read")
}

test "fixture failures exercise the unary retry path" {
    let request = relay_test_request();
    let model = relay_test_fixture_model();
    let fixture = relay_required(model.fixture, "fixture");
    fixture.failures = 2;
    request.model = model;
    let result = relay_invoke(request);
    assert.is_true(result.ok);
    assert.equal(result.usage?.input_tokens, 11)
}

test "fixture failures exercise the streaming retry path" {
    let request = relay_test_request();
    let model = relay_test_fixture_model();
    let fixture = relay_required(model.fixture, "fixture");
    fixture.failures = 2;
    request.model = model;
    let events: RelayStreamEvent[] = [];
    let result = relay_invoke_stream(request, (event) -> {
        events.push(event);
        null
    });
    assert.is_true(result.ok);
    let text = events
        .filter((event) -> {
            event.kind == RelayStreamEventKind.TextDelta
        })
        .map((event) -> {
            event.text ?? ""
        })
        .join("");
    assert.equal(text, "hello from fixture")
}

test "fixture validation rejects bad lengths" {
    let model = relay_test_fixture_model();
    let fixture = relay_required(model.fixture, "fixture");
    fixture.text_length = 0;
    assert.is_true(relay_validation_fails(model))
}

test "fixture model round trips through json" {
    let request = relay_test_request();
    request.model = relay_test_fixture_model();
    let decoded = baml.json.decode<RelayRequest>(baml.json.stringify(request));
    assert.equal(decoded.model.kind, RelayModelKind.Fixture);
    assert.equal(decoded.model.fixture?.text, "hello from fixture");
    assert.equal(decoded.model.fixture?.input_tokens, 11);
    let result = relay_invoke(decoded);
    assert.is_true(result.ok);
    assert.equal(result.usage?.input_tokens, 11)
}
