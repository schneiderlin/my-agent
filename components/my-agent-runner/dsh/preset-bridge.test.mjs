import assert from 'node:assert/strict'
import { test } from 'node:test'
import { promptContent } from './preset-bridge.mjs'

const agent = { model: { current: () => ({ provider: 'local', model: 'current' }) } }
const image = { name: 'screenshot.png', media_type: 'image/png', data_base64: 'AQ==' }

function context(inputModalities, admitPromptContent) {
  return {
    llm: { resolveModelInfo: async () => ({ inputModalities }) },
    attachments: { admitPromptContent },
  }
}

test('image-only prompts are delivered as durable DSH attachment references', async () => {
  const attachment = { type: 'image', attachment: { id: 'stored-image' } }
  const ctx = context(['text', 'image'], async (content) => {
    assert.deepEqual(content, [{ type: 'image', name: image.name, mediaType: image.media_type, data: 'AQ==' }])
    return [attachment]
  })
  assert.deepEqual(await promptContent(ctx, agent, { text: '', images: [image] }), [attachment])
})

test('text-only models reject image prompts before attachment admission', async () => {
  const ctx = context(['text'], () => assert.fail('Image must not be admitted'))
  await assert.rejects(promptContent(ctx, agent, { text: 'Look', images: [image] }), /does not support image/)
  assert.deepEqual(await promptContent(ctx, agent, { text: 'Hello' }), [{ type: 'text', text: 'Hello' }])
})
