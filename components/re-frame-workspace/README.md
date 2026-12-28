# re-frame-workspace

The host owns the state and interprets product commands. Require
`com.zihao.re-frame-workspace.interface` for the model, `.interface.geometry`
for sizing and hit testing, and `.interface.view` for the Reagent surface.
Serve `resources/public` and load `/re-frame-workspace/workspace.css` with
the host's `--web-ui-*` theme tokens.

```clojure
(workspace/initial-state
 {:root {:kind :panel :id :main :tabs [:editor] :selected :editor}
  :views {:editor {:type :editor :title "Editor" :closable? true}}} [])

[view/workspace {:state state :renderers {:editor render-editor}
                 :on-command dispatch-command!}]
```

Feed commands to `workspace/command-result` and store its `:state`. On a
rejected split the host can emit `[::view/shake-panel [region-selector
shake-panel-id]]`. Use `workspace/reveal` to select an existing tab outside
the zoomed region. `workspace/visible-panels` gives the selected views that
can demand live resources.

Use stable keyword or string view IDs. The renderer receives the view record
with `:id`, `:panel-id`, `:display-mode` and `:visible?`. Return a stable
component keyed by view identity, never by panel or tab position. Hidden views
stay mounted. The host controls bindings, persistence and resource lifetimes.

In My Agent Playbook, open `#/playbook?scene=my-agent-web.ui.workspace/desktop`.
Edit the Composer draft, scroll History, then dock and zoom them. Their instance
numbers, draft and scroll position should survive.
