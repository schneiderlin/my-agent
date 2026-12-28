import assert from 'node:assert/strict'
import { test } from 'node:test'
import { observeAssistant } from './stream-bridge.mjs'

test('previews arrive before settlement; a retry commits only the authoritative message', () => {
  const items = []
  const log = new Map()
  const observe = observeAssistant((item) => items.push(item))
  const agent = { session: { eventAt: (seq) => log.get(seq) } }
  const frame = (attemptId, type, fields) => observe(agent, { attemptId, type, ...fields })
  const chunk = (id, text) => frame(id, 'chunk', { chunk: { type: 'text-delta', text } })

  frame('failed', 'start')
  chunk('failed', 'stale')
  assert.deepEqual(items, [{ kind: 'item.delta', item_id: 'failed', offset: 0, text: 'stale' }])
  frame('failed', 'end', { outcome: { kind: 'committed', eventType: 'assistant/attempt', seq: 7 } })
  chunk('failed', 'late')

  frame('success', 'start')
  chunk('success', '🙂')
  chunk('success', 'draft')
  log.set(8, {
    type: 'assistant/message',
    data: { message: { content: [{ type: 'text', text: '🙂 final' }] } },
  })
  frame('success', 'end', { outcome: { kind: 'committed', eventType: 'assistant/message', seq: 8 } })

  assert.deepEqual(items.slice(1), [
    { kind: 'item.discard', item_id: 'failed' },
    { kind: 'item.delta', item_id: 'success', offset: 0, text: '🙂' },
    { kind: 'item.delta', item_id: 'success', offset: 2, text: 'draft' },
    { kind: 'item.final', item_id: 'success', text: '🙂 final' },
  ])
})

test('committed tool-only requests report cached and uncached input', () => {
  const items = []
  const observe = observeAssistant((item) => items.push(item))
  const agent = { session: { eventAt: () => ({
    type: 'assistant/message',
    data: { message: { content: [{ type: 'tool-call' }] },
      usage: { inputTokens: 29899, cacheReadTokens: 20480, outputTokens: 1140 } },
  }) } }
  observe(agent, { type: 'start', attemptId: 'tool-only' })
  observe(agent, { type: 'end', attemptId: 'tool-only',
    outcome: { kind: 'committed', eventType: 'assistant/message', seq: 12 } })
  assert.deepEqual(items, [{ kind: 'request.usage', item_id: '12',
    input_tokens: 50379, cached_input_tokens: 20480, output_tokens: 1140 }])
})
