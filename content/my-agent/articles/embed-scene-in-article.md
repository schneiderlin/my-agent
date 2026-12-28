---
slug: embed-scene-in-article
title: "UI 组件是怎么嵌入到文章的"
date: 2026-12-03
---

本站的部分文章, 例如 [《多 Agent 协助上线》](/articles/thread-collaboration) 里面内嵌了一个 My Agent 实际 APP 里面的 UI 组件, 样式, 交互都是一样的.  
这是怎么做的, 哪些代码可以复用, 哪些要隔离开.  

## 可以复用的部分
View function 是个纯函数, 
```clojure
(view {:data fixture-data})
```
输出的是纯数据 html + css.
如果组件是纯静态无按钮无交互之类的, 这样就已经完成了.

如果是有交互的, view 函数的事件 handler 应该输出一个"用户意图"纯数据.
例如
```clojure
(counter {:value 0
          :on-click (fn [_e] :increment)})
```
把浏览器的 on click dom event `_e` 转换成了"用户意图" `:increment`.
用户意图的部分, 是应该复用的, UI 组件应该屏蔽掉 dom event 的细节, 返回业务 level 的用户意图.

## 不应该复用的部分
用户意图的解释器, 应该是各自独立的, APP 和文章都可以自己有一份.
这样在正式 APP 里面, 某个输入框的发送按钮, 可以解释成是发送给 AI Agent. 内嵌在文章里面的时候, 可以是解释成发送给每个内存的 list, 只要能显示出来就行, 不用实际调用 AI.

```clojure
;; 正式 APP 里面用
(defn intent-interpreter [intent]
  (dispatch-llm (:msg intent)))

;; 文章里面用
(defonce !chat-history (atom []))

(defn intent-interpreter [intent]
  (swap! !chat-history conj (:msg intent)))
```
