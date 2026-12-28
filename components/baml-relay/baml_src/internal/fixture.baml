// Deterministic fixture model for tests and benchmarks. It implements the same
// ai.Client / ai.stream.StreamingClient surface as a provider client but never
// performs network I/O.

function relay_fixture_config(model: RelayModel) -> RelayFixture {
    model.fixture
        ?? RelayFixture {
            mode: null,
            text: null,
            reasoning: null,
            text_length: null,
            seed: null,
            input_tokens: null,
            output_tokens: null,
            reasoning_tokens: null,
            tool_name: null,
            tool_args_json: null,
            chunk_size: null,
            failures: null,
            failure_message: null,
        }
}

function relay_fixture_client(model: RelayModel) -> RelayFixtureClient {
    RelayFixtureClient { model_id: model.id, fixture: relay_fixture_config(model), attempts: 0 }
}

function relay_fixture_seed_bytes(seed: int) -> uint8array {
    let raw = `${seed}`.to_utf8().to_array();
    let bytes: int[] = [];
    for (let index in baml.iter.Range.new(0, 32)) {
        let at = index % raw.length();
        bytes.push(raw.at(at) ?? 0);
    }
    baml.Uint8Array.from_array(bytes) catch_all (_e) {
        _ => baml.sys.panic("fixture seed bytes are invalid")
    }
}

function relay_fixture_random_text(fixture: RelayFixture) -> string {
    let length = fixture.text_length ?? 64;
    if (length <= 0) {
        return "";
    }
    let rng: baml.random.Rng = if let seed: int = fixture.seed {
        baml.random.Xoshiro256PlusPlus.new(seed = relay_fixture_seed_bytes(seed))
    } else {
        baml.random.SystemRandom.get()
    };
    let alphabet = "abcdefghijklmnopqrstuvwxyz ";
    let out = "";
    for (let _index in baml.iter.Range.new(0, length)) {
        let offset = (rng.random_int() % 27 + 27) % 27;
        out += alphabet.slice(offset, offset + 1);
    }
    out
}

function relay_fixture_text(fixture: RelayFixture) -> string {
    let mode = fixture.mode ?? RelayFixtureMode.Fixed;
    match (mode) {
        RelayFixtureMode.Fixed => fixture.text ?? "fixture response",
        RelayFixtureMode.Random => relay_fixture_random_text(fixture),
    }
}

function relay_fixture_usage(fixture: RelayFixture, text: string) -> ai.events.Usage {
    ai.events.Usage {
        input_tokens: fixture.input_tokens ?? 0,
        output_tokens: fixture.output_tokens ?? text.length(),
        cached_input_tokens: null,
        reasoning_tokens: fixture.reasoning_tokens,
        cache_write_input_tokens: null,
        uncached_input_tokens: null,
    }
}

function relay_fixture_tool(fixture: RelayFixture) -> ai.content.ToolUse? {
    if let name: string = fixture.tool_name {
        let args: map<string, unknown> = if let raw: string = fixture.tool_args_json {
            baml.json.decode<map<string, unknown>>(raw) catch_all (_e) {
                _ => {
                    throw ai.errors.InvalidResponse {
                        provider: "fixture",
                        message: "fixture tool_args_json is invalid",
                        raw_body: raw,
                        status_code: null,
                    }
                }
            }
        } else {
            {}
        };
        ai.content.ToolUse { id: "fixture-tool-1", name: name, args: args }
    } else {
        null
    }
}

function relay_fixture_call(model_id: string, usage: ai.events.Usage? = null) -> ai.events.ModelCall {
    ai.events.ModelCall {
        resolved_model: ai.events.ModelKey { provider: "fixture", model: model_id },
        usage: usage,
        timing: ai.events.Timing {},
    }
}

function relay_fixture_turn(fixture: RelayFixture, model_id: string) -> ai.ModelTurn {
    let text = relay_fixture_text(fixture);
    let content: ai.content.ModelBlock[] = [];
    if let reasoning: string = fixture.reasoning {
        content.push(ai.content.Reasoning { summary: reasoning });
    }
    content.push(ai.content.Text { text: text });
    if let tool: ai.content.ToolUse = relay_fixture_tool(fixture) {
        content.push(tool);
    }
    ai.ModelTurn {
        parsed_output: null,
        content: content,
        stop_reason: ai.content.StopReason.Complete,
        requested_model: model_id,
        calls: [relay_fixture_call(model_id, usage = relay_fixture_usage(fixture, text))],
        child_turns: [],
    }
}

class RelayFixtureStreamState {
    fixture: RelayFixture,
    text: string,
    chunks: string[],
    cursor: int,
    reasoning_emitted: bool,
    tool_emitted: bool,
    meta_emitted: bool,
    terminal_emitted: bool,
}

function relay_fixture_next_event(
    state: RelayFixtureStreamState,
) -> ai.stream.Event | ai.stream.Done {
    if (state.terminal_emitted) {
        return ai.stream.Done {};
    }
    if (!state.reasoning_emitted) {
        state.reasoning_emitted = true;
        if let reasoning: string = state.fixture.reasoning {
            if (reasoning != "") {
                return ai.stream.ReasoningDelta { summary: reasoning };
            }
        }
    }
    if (state.cursor < state.chunks.length()) {
        let chunk = state.chunks.at(state.cursor) ?? "";
        state.cursor += 1;
        return ai.stream.TextDelta { text: chunk };
    }
    if (!state.tool_emitted) {
        state.tool_emitted = true;
        if let tool: ai.content.ToolUse = relay_fixture_tool(state.fixture) {
            return ai.stream.ToolUseDone { tool_use: tool };
        }
    }
    if (!state.meta_emitted) {
        state.meta_emitted = true;
        let usage = relay_fixture_usage(state.fixture, state.text);
        return ai.stream.TurnMeta {
            stop_reason: ai.content.StopReason.Complete,
            usage: usage,
        };
    }
    state.terminal_emitted = true;
    ai.stream.TurnDone {}
}

function relay_fixture_stream(fixture: RelayFixture, model_id: string) -> ai.stream.TurnStream {
    let text = relay_fixture_text(fixture);
    let chunk_size = (fixture.chunk_size ?? 16).max(1);
    let chunks: string[] = [];
    let index = 0;
    while (index < text.length()) {
        let end = (index + chunk_size).min(text.length());
        chunks.push(text.slice(index, end));
        index = end;
    }
    let state = RelayFixtureStreamState {
        fixture: fixture,
        text: text,
        chunks: chunks,
        cursor: 0,
        reasoning_emitted: false,
        tool_emitted: false,
        meta_emitted: false,
        terminal_emitted: false,
    };
    ai.stream.TurnStream.from_event_source(
        () -> {
            match (relay_fixture_next_event(state)) {
                let done: ai.stream.Done => done,
                let event: ai.stream.Event => [event],
            }
        },
        call = relay_fixture_call(model_id),
        close = () -> {
            null
        },
    )
}

class RelayFixtureClient {
    model_id: string,
    fixture: RelayFixture,
    attempts: int,

    implements ai.Client {
        function provider(self) -> string { "fixture" }

        function requested_model(self) -> string {
            self.model_id
        }

        function render(self, input: ai.ModelTurnInput) -> baml.http.Request {
            baml.http.Request {
                method: "POST",
                url: "fixture://relay",
                headers: {},
                body: "",
                timeout: null,
                connect_timeout: null,
            }
        }

        function invoke(self, input: ai.ModelTurnInput) -> ai.ModelTurn {
            self.attempts += 1;
            if (self.attempts <= (self.fixture.failures ?? 0)) {
                throw ai.errors.NetworkFailure {
                    provider: "fixture",
                    detail: self.fixture.failure_message ?? "fixture transient failure",
                    status_code: null,
                    raw_body: null,
                };
            }
            relay_fixture_turn(self.fixture, self.model_id)
        }
    }

    implements ai.stream.StreamingClient {
        function invoke_stream(self, input: ai.ModelTurnInput) -> ai.stream.TurnStream {
            self.attempts += 1;
            if (self.attempts <= (self.fixture.failures ?? 0)) {
                throw ai.errors.NetworkFailure {
                    provider: "fixture",
                    detail: self.fixture.failure_message ?? "fixture transient failure",
                    status_code: null,
                    raw_body: null,
                };
            }
            relay_fixture_stream(self.fixture, self.model_id)
        }
    }
}
