---
slug: thread-collaboration
title: "多 Agent 协助上线"
date: 2026-12-03
---

Agent 现在多了 `spawn_thread`, `send_message`, `read_thread`, `list_threads` 这几个工具.

`spawn_thread`, 创建一个新的会话, 和原会话隔离的上下文.  
`send_message`, 指定一个会话, Agent 发消息给该对话. 即 Agent 发消息给另一个 Agent  
`read_thread`, 读另一个会话的内容    
`list_threads`, 查看当前用户有哪些会话  

下面用虚构的图书馆案例演示两个 Agent 如何分工。点击会话名，可以查看对方收到的任务和回复。

{{demo:thread-collaboration-interface-audit}}

实测发现 deepseek v4.1 flash 会在遇到有做比较大的, 可以并行的任务时, 主动开多个会话并行做.   
gpt 6.2 需要明确说 "开启新 thread 做 xxx".  

多会话之间协助工作, 已经是模型都会做的事情了. 下一步应该就是设置 Agent 之间的分工, hierarchy 之类的.   
不同的 Agent 负责不同领域, 可以加载不同的 toolset. 例如专门看 email 的 Agent, 非常清楚 Gmail, Outlook 等等的各种 api. 分工解决了通用 Agent 的 tool/skill 不断膨胀的问题.  
