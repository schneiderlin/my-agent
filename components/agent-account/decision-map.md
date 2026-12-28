# Decision map

- [Datalevin business store](../../docs/decisions/my-agent-datalevin.md)
  Affects: account authority, pairing and credential transactions.
- [My Agent Desktop](../../docs/decisions/my-agent-desktop.md)
  Affects: trusted local identity bootstrap and desktop session handoff.
- [Missionary JVM accounts and authentication](../../docs/decisions/missionary-auth.md)
  Constrains account ownership, the device-code authorization flow, credential
  storage, and the runner identity this brick resolves for the product host.
- [Missionary Administrator Console](../../docs/decisions/missionary-admin-console.md)
  Constrains the single privileged role: `admin` also carries the retired
  console's cross-account powers, keeps the administrator-facing `label` distinct
  from role and identity, and records no administrator audit trail.
