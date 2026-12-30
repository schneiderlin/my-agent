# Flow Transport

`com.zihao.flow-transport.interface/serve!` and the browser's
`com.zihao.flow-transport.interface.browser/remote-flow` multiplex discrete
Missionary flows over an EDN WebSocket. The browser shares one socket per URL.
The transport never replays; [re-frame-runtime](../re-frame-runtime/README.md)
owns subscription lifetimes and reconnects for re-frame2 apps.

On the JVM, `com.zihao.flow-transport.interface.ring/channel` adapts a Ring
socket and a host-owned close callback. Wrap the server handler once with
`wrap-keepalive`. The browser entry point does not load Ring. Hosts may supply
an `opening-message` method for authentication before the first subscription.

`wire-edn` is a local fork of the CLJS EDN reader from `org.clojure/tools.reader`
1.5.2 ([EPL 1.0](epl-v10.html)). It scans runs of ordinary string characters
at once and delegates escapes to the original reader code. When upgrading
`tools.reader`, check the `StringReader` / `PushbackReader` fields used by the
fast path and rerun the differential reader tests. Other `cljs.reader` callers
are unaffected.
