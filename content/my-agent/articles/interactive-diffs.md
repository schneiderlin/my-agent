---
slug: interactive-diffs
title: "Reading a Diff Without Losing the Thread"
date: 2026-10-24
description: "A small interactive example of the diff viewer used inside My Agent conversations."
---

## Context should be available, not compulsory

Most changes only need a few surrounding lines. The viewer starts with the meaningful edit and lets the reader reveal omitted context without asking the server to recompute anything.

{{demo:diff-context}}

The example above is rendered from repository-owned fixture data. Expanding the gap only changes local browser state, so a public article never gains access to an anonymous execution or business API.
