// Replay reasoning using the same concrete provider identity as this call.
test "custom reasoning replay renders with historical catalogue identity" {
    let request = relay_test_request();
    let model = relay_test_custom_model(1024);
    model.reasoning_replay = true;
    request.model = model;
    request.agent_turn
        = RelayAgentTurnInput {
            prompt: "Answer with the available evidence.",
            journal: ai.Journal {
                log: [
                    ai.events.AssistantMessage {
                        content: [
                            ai.content.Reasoning { summary: "prior reasoning" },
                            ai.content.Text { text: "prior answer" },
                        ],
                        requested_model: "historical-catalogue-id",
                    },
                    ai.events.UserMessage {
                        content: [ai.content.Text { text: "continue" }],
                        metadata: {},
                    },
                ],
            },
            tools: [],
        };
    let selected = relay_client(model);
    let input = relay_agent_turn_input(request, replay_client = selected);
    let rendered = selected.render(input);
    assert.contains(rendered.body, `"reasoning_content":"prior reasoning"`);
    assert.contains(rendered.body, "prior answer")
}

test "responses separates frozen instructions from replayed history" {
    let request = relay_test_request();
    request.model = RelayModel {
        ...relay_test_custom_model(1024),
        protocol: RelayModelProtocol.OpenAIResponses,
        request_body: `{"prompt_cache_key":"session-a","reasoning":{"effort":"medium"}}`,
    };
    let turn = relay_required(request.agent_turn, "missing turn");
    turn.journal.log.push(ai.events.UserMessage.of(["first"]));
    turn.journal.log.push(ai.events.AssistantMessage {
        content: [
            ai.content.Text {
                text: "prior answer",
            },
        ],
        requested_model: "historical-catalogue-id",
    });
    turn.journal.log.push(ai.events.UserMessage.of(["continue"]));
    let selected = relay_client(request.model);
    let input = relay_agent_turn_input(request, replay_client = selected);
    let rendered = selected.render(input);
    let body = baml.json.decode<RelayTestResponsesBody>(rendered.body);
    assert.equal(body.instructions, turn.prompt);
    assert.equal(body.input.map((m) -> { m.role }), [
        "user",
        "assistant",
        "user",
    ]);
    assert.equal(body.input.map((m) -> { m.content[0].text }), [
        "first",
        "prior answer",
        "continue",
    ]);
    assert.contains(rendered.body, `"prompt_cache_key":"session-a"`);
    assert.contains(rendered.body, `"effort":"medium"`);
    assert.equal(turn.journal.log.length(), 3)
}
