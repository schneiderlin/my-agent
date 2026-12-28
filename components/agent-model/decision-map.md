# Decision map

- [Datalevin business store](../../docs/decisions/my-agent-datalevin.md)
  Affects: account-owned catalogue writes and credential boundaries.
- [My Agent Desktop](../../docs/decisions/my-agent-desktop.md)
  Affects: local ChatGPT grants and provider-specific egress selection.
- [Model-Facing Image Limits](../../docs/decisions/my-agent-model-image-limits.md)
  Affects: provider budgeting and conversion of selected image references.
- [Missionary model configuration and SDK execution](../../docs/decisions/missionary-model-config.md)
  Constrains user authority, safe DTOs, official presets, per-execution
  model resolution and current credential reads.
- [My-Agent Server-Owned Global Skills](../../docs/decisions/my-agent-server-skills.md)
  Constrains the prompt catalog this adapter renders: Runner rows keep their
  `(path)`, Server rows are pathless `[server]` rows, and a catalog without a
  Server row keeps the original bytes.
- [Missionary Administrator Console](../../docs/decisions/missionary-admin-console.md)
  Constrains the credential surface: an administrator may set or remove another
  user's provider credential, and no administrator path ever reads a secret back.
- [Native FreeHand](../../docs/decisions/my-agent-agent-definitions.md#native-freehand)
  Affects: opt-in relay input capture, content-addressed storage and Round replay.
