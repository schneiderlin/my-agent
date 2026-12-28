# Agent Flow

`com.zihao.agent-flow.interface/serve!` and the browser's
`com.zihao.agent-flow.interface.browser/remote-flow` multiplex discrete
Missionary flows over an EDN WebSocket. The browser shares one socket per URL.
The transport never replays; [re-frame-runtime](../re-frame-runtime/README.md)
owns subscription lifetimes and reconnects for re-frame2 apps.

`wire-edn` is a local fork of the CLJS EDN reader from `org.clojure/tools.reader`
1.5.2 ([EPL 1.0](epl-v10.html)). It scans runs of ordinary string characters
at once and delegates escapes to the original reader code. When upgrading
`tools.reader`, check the `StringReader` / `PushbackReader` fields used by the
fast path and rerun the differential reader tests. Other `cljs.reader` callers
are unaffected.
