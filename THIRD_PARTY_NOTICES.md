# My Agent third-party notices

The root MIT license covers My Agent's original work only. Keep the notices
below, embedded notices and original license files with redistributions.
Source links identify the corresponding upstream versions. Distributors must
also provide the source of any covered changes they make.

## Source and web assets

- `components/flow-transport/src/com/zihao/flow_transport/wire_edn.cljs` modifies
  [tools.reader 1.5.2](https://github.com/clojure/tools.reader/tree/v1.5.2)
  (Nicola Mometto, Rich Hickey and contributors, EPL-1.0). Its header records
  the changes. The full modified source and `components/flow-transport/epl-v10.html`
  accompany Desktop under `licenses`.
- [re-frame-component](https://github.com/schneiderlin/re-frame-component/tree/d4d1106e2fe081438843e1861cf1f18f59916a66)
  and [re-frame-playbook](https://github.com/schneiderlin/re-frame-playbook/tree/38a96fb3b83cfc06ee768d0cd3c2f56629579fde)
  include their MIT licenses in their component directories.
- [re-frame-workspace](https://github.com/schneiderlin/re-frame-workspace) is a pinned
  submodule. Its MIT terms and copyright notice match the root `LICENSE`.
- The generated StyleX bridge includes StyleX and styleq. See `third_party/`
  for their MIT notices. The syntax parsers and queries, fonts and math
  renderer retain their licenses in `public/syntax`, `public/fonts` and
  `public/math-rendering` respectively.
- `npm.txt` in the packaged licenses identifies the installed production
  dependencies and includes their supplied notices. The list can include
  packages omitted by the bundler. Mermaid includes its own third-party notices.
  `marks-pane` and `path-webpack` by Fred Chasen are MIT licensed; the MIT
  permission and warranty terms in LICENSE apply to those packages as well.

## Runner

- [WebView](https://github.com/webview/webview/tree/3ab4b5d722438fc8a13e6ca830c5e2372d19a01d)
  is MIT licensed. See `webview-LICENSE` and the accompanying OpenSSL 3
  license (Apache-2.0) in the package.
- [Jolt 0.8.34](https://github.com/jolt-lang/jolt/tree/v0.8.34) is EPL-2.0.
  `third_party/jolt` contains LICENSE, NOTICE and the dependency texts from
  the official macOS arm64 release. The Homebrew formula omits the latter.
  The following unmodified Jolt libraries are available under EPL-2.0:
  [db](https://github.com/jolt-lang/db/tree/de769b677eaec6be25dfb8c9a4f334e1bd57a574),
  [http-client](https://github.com/jolt-lang/http-client/tree/5a9706e093d09d480c1d8ad70d8b64dfa505398d),
  [time](https://github.com/jolt-lang/time/tree/753905d0e694600f593b9904e880a8a8379fb7b1).
  See also [clojure.jdbc](https://github.com/yogthos/clojure.jdbc/tree/f6c88efb2db79533047f2aa8c4e490cfed500bcd)
  and `third_party/clojure-jdbc-LICENSE`.
- Code intelligence includes clj-kondo, Corretto and JVM libraries. See
  `intelligence/NOTICE.txt`, `intelligence/runtime/legal` and the JARs.

## JVM dependencies in Runner and Desktop

`third_party/jvm/libraries.tsv` lists the reviewed versions for both classpaths,
including the license option used, the text location and the upstream Maven
directory. Match the JAR names in `intelligence/NOTICE.txt` and Desktop's
`server/jvm-libraries.txt` to this table. `jar!/` means a file inside that
unmodified JAR. Windows Desktop preserves the server JAR notices separately
in `server/licenses/jvm-embedded.txt` because it ships a native executable.
For sources, use the source in the JAR or the corresponding
`-sources.jar` and SCM references in the upstream POM. Keep embedded notices.

The additional texts under `third_party/jvm` come from the corresponding
upstream releases. Netty's `netty-NOTICE.txt` references the adjacent `license/`
directory. `zstd.txt` covers Zstandard in zstd-jni; see also
`third_party/jolt/licenses/BSD-2-lz4.txt` for LZ4. The ASM notice comes from
the 9.2 source header. The http-client attribution comes from the
[0.3.11 README](https://github.com/babashka/http-client/tree/v0.3.11#license).
Review the table and add any new texts when changing JVM dependencies.

## Local server

- [BAML bridge source](https://github.com/schneiderlin/baml/tree/e75eaacb4ebbdb4618cdd1411b4c6132b4a1e4bd)
  is provided under `BAML-LICENSE`. `rust.txt` lists the bridge's runtime
  dependencies with source URLs and notices, including the MPL-2.0 source
  for [option-ext 0.2.0](https://crates.io/crates/option-ext/0.2.0).
- [Datalevin 1.2.12](https://clojars.org/datalevin/versions/1.2.12) is EPL-2.0.
  See `third_party/jolt/LICENSE` for the EPL-2.0 text. `jvm-libraries.txt`
  maps numbered classpath entries to upstream artifacts. The macOS bundle
  includes the original dependency JARs and their embedded notices.
