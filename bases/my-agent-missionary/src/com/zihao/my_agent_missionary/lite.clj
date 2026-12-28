(ns com.zihao.my-agent-missionary.lite
  "Independent, server-rendered access to existing threads when the main UI is unavailable."
  (:require [clojure.string :as str]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.agent-learning.interface :as learning]
            [com.zihao.agent-session-state.interface :as state]
            [missionary.core :as m]
            [ring.util.codec :as codec])
  (:import [java.io InputStream]
           [java.nio.charset StandardCharsets]
           [java.security MessageDigest]
           [java.util HexFormat]))

(defn- escape [value]
  (str/escape (str value) {\& "&amp;" \< "&lt;" \> "&gt;" \" "&quot;" \' "&#39;"}))

(defn- thread-url [id]
  (str "/lite?" (codec/form-encode {"thread" id})))

(def ^:private styles
  "*{box-sizing:border-box}html{color-scheme:light dark}body{margin:0;font:1rem/1.55 system-ui,sans-serif;
  color:CanvasText;background:Canvas}main{max-width:74ch;margin:auto;padding:clamp(1rem,4vw,2rem)}
  header,article,form{border-bottom:1px solid GrayText;padding-block:1rem}header{padding-top:0}
  h1,h2,p{margin:0 0 .5rem}h1{font-size:1.1rem}h2{font-size:1.5rem;line-height:1.25}
  a{color:LinkText;text-underline-offset:.18em}a,button{min-height:44px}li{padding-block:.4rem}
  label{display:block;font-weight:600;margin-bottom:.4rem}textarea,input,button{font:inherit}
  textarea,input{width:100%;padding:.6rem}button{padding:.4rem .9rem;margin-top:.5rem}
  article p{margin:0;white-space:pre-wrap}article strong{display:block;font-size:.875rem;margin-bottom:.35rem}
  article,h2,li{overflow-wrap:anywhere}:focus-visible{outline:2px solid LinkText;outline-offset:3px}")

(def ^:private live-script
  "const region = document.querySelector('[data-live]');
let tag = region.dataset.version;
async function follow() {
  while (true) {
    try {
      const response = await fetch('/lite/updates' + location.search, {
        headers: {'X-Lite-Version': tag}, cache: 'no-store'
      });
      if (response.status === 401 || response.status === 404) {
        document.querySelector('#connection').textContent = '实时更新已停止，请刷新页面。';
        return;
      }
      if (response.status === 204) {
        document.querySelector('#connection').textContent = '';
        continue;
      }
      if (!response.ok) throw new Error('Update failed');
      // Only same-origin Lite markup; the server escapes all thread data.
      region.innerHTML = await response.text();
      tag = response.headers.get('x-lite-version');
      document.querySelector('#connection').textContent = '';
    } catch (_) {
      document.querySelector('#connection').textContent = '实时更新暂不可用，可以手动刷新。';
      await new Promise(resolve => setTimeout(resolve, 2000));
    }
  }
}
follow();")

(defn- page [status content]
  {:status status
   :headers {"content-type" "text/html; charset=utf-8"
             "cache-control" "no-store"
             "x-content-type-options" "nosniff"
             "referrer-policy" "origin"
             "content-security-policy" (str "default-src 'none'; style-src 'unsafe-inline'; "
                                            "script-src 'self'; connect-src 'self'; "
                                            "form-action 'self'; frame-ancestors 'none'; base-uri 'none'")}
   :body (str "<!doctype html><html lang='zh-CN'><head><meta charset='utf-8'>"
              "<meta name='viewport' content='width=device-width,initial-scale=1'>"
              "<title>My Agent Lite</title><style>" styles "</style></head><body><main>"
              "<header><h1>My Agent Lite</h1><a href='/lite'>会话列表</a></header>"
              content "</main></body></html>")})

(defn- login-page [accounts]
  (page 401 (str "<h2>登录以继续</h2>"
                 (when (:github-identity! accounts)
                   "<p><a href='/auth/github/begin?return_to=/lite'>使用 GitHub 登录</a></p>")
                 (when (:send! accounts)
                   (str "<form method='post' action='/lite/sign-in'>"
                        "<label for='email'>邮箱</label><input id='email' name='email' type='email' "
                        "autocomplete='email' maxlength='254' required><button>发送登录链接</button></form>")))))

(defn- form [request]
  (when-not (str/starts-with? (get-in request [:headers "content-type"] "")
                             "application/x-www-form-urlencoded")
    (throw (ex-info "Form required" {:status 415 :code :form_required})))
  (let [body (:body request)
        bytes (if (instance? InputStream body)
                (.readNBytes ^InputStream body 65537)
                (.getBytes ^String (or body "") StandardCharsets/UTF_8))]
    (when (> (alength bytes) 65536)
      (throw (ex-info "Form too large" {:status 413 :code :request_too_large})))
    (codec/form-decode-map (String. bytes StandardCharsets/UTF_8))))

(defn- signed-in-link-request [accounts request]
  (account/require-origin! accounts request)
  (let [result (account/handler accounts
                 (assoc request :uri "/auth/email/request"
                   :body (codec/form-encode {"email" (get (form request) "email") "return_to" "/lite"})))]
    (if (= 202 (:status result))
      (page 202 "<h2>请查收邮件</h2><p>如果邮箱可以登录，请打开收到的链接，再返回会话列表。</p>")
      (page (:status result) "<h2>无法发出登录链接</h2><p>请返回，检查邮箱后再试。</p>"))))

(defn- title [row id]
  (or (not-empty (:title row)) id))

(defn- index-page [{:keys [sessions]}]
  (page 200
    (str "<h2>最近会话</h2>"
         (if (seq sessions)
           (str "<ul>"
                (apply str (for [[id row] (sort-by (fn [[id row]] [(- (or (:activity-at row) 0)) id]) sessions)]
                             (str "<li><a href='" (escape (thread-url id)) "'>"
                                  (escape (title row id)) "</a></li>")))
                "</ul>")
           "<p>还没有可继续的会话。</p>"))))

(defn- message-html [label text]
  (when-not (str/blank? text)
    (str "<article><strong>" label "</strong><p>" (escape text) "</p></article>")))

(def ^:private round-failure-reasons
  "Lite is the recovery surface: it says what failed and what to do about it, in
   the same classification the main UI uses. It has no settings, so a failure the
   user must fix there sends them back to the main UI."
  {:auth "模型授权失败：请回主界面设置，更新这个模型服务的密钥。"
   :rate-limit "模型服务限流或额度已用尽，请稍后重试。"
   :transport "没能连上模型服务（网络或代理中断），请检查网络后重试。"
   :timeout "模型响应超时，请重试。"
   :context-overflow "本轮上下文超出模型窗口，请回主界面新建线程。"
   :config "模型配置不可用：请回主界面检查模型名称与 Provider 设置。"
   :request "模型服务拒绝了本次请求：请检查模型名称、参数或本轮内容后重试。"
   :provider "模型服务返回了异常结果，请稍后重试。"
   :validation "本次响应没有通过服务端校验，请重试。"
   :unknown "模型本轮生成失败，请重试。"})

(defn- failure-html
  "One failed Round, as a reason the reader can act on."
  [{:keys [error]}]
  (let [{:keys [kind facts]} (state/classify-failure error)
        reason (get round-failure-reasons kind (:unknown round-failure-reasons))
        detail (state/failure-detail-line facts)]
    (message-html "本轮失败"
                  (str (when (:compaction? facts) "上下文压缩阶段：")
                       reason
                       (when detail (str "（" detail "）"))))))

(defn- transcript [id {:keys [turns pending-inputs status execution-held? metadata]}]
  (let [recent (take-last 20 (sort-by key turns))
        retry-target (when (and (= :paused status) (not execution-held?)
                                (not (get-in metadata [:config :read-only?])))
                       (first (for [[turn-id turn] recent
                                    :when (= :paused (:status turn))
                                    :let [[round-id round] (last (sort-by key (:rounds turn)))]
                                    :when (and (= :failed (:status round))
                                               (:retryable? (state/classify-failure (:error round))))]
                                [turn-id round-id])))
        waiting? (some (fn [[_ turn]]
                         (some (fn [round]
                                 (some (fn [[id call]]
                                         (and (= learning/question-tool (:name call))
                                              (= :running (get-in round [:tools id :status]))))
                                   (:tool-calls round)))
                           (vals (:rounds turn))))
                   (filter #(= :running (:status (val %))) recent))
        messages (str (apply str (for [[_ turn] recent]
                                   (str (apply str (map #(message-html "你" (:text %)) (:user-messages turn)))
                                        (apply str (for [[_ round] (sort-by key (:rounds turn))]
                                                     (str (message-html "Agent" (if-let [result (:result round)]
                                                                                   (:text result) (:text round)))
                                                          (when (= :failed (:status round))
                                                            (failure-html round))))))))
                      (apply str (map #(message-html "你 · 排队中" (:text %)) pending-inputs)))]
    (str "<p role='status'>"
         (cond execution-held? "执行已暂停，Lite 无法恢复。"
               waiting? "等待你回答问题，请在主界面处理。"
               (= :paused status) "执行失败并暂停。"
               (= :failed status) "执行失败。"
               (= :running status) "Agent 正在运行。"
               :else "没有正在运行的任务。")
         "</p>"
         (when-let [[turn-id round-id] retry-target]
           (str "<form action='" (escape (str "/lite/retry?" (codec/form-encode {"thread" id}))) "' method='post'>"
                "<input type='hidden' name='turn_id' value='" turn-id "'>"
                "<input type='hidden' name='round_id' value='" round-id "'>"
                "<button type='submit'>重试该轮</button></form>"))
         (if (seq messages) messages "<p>暂无纯文本消息。</p>"))))

(defn- version [^String html]
  (str \" (.formatHex (HexFormat/of) (.digest (MessageDigest/getInstance "SHA-256")
                                              (.getBytes html StandardCharsets/UTF_8))) \"))

(defn- thread-page [id summary session]
  (let [html (transcript id session)
        read-only? (get-in session [:metadata :config :read-only?])]
    (page 200
      (str "<h2>" (escape (title summary id)) "</h2>"
           (when-not read-only? "<a href='#text'>跳到输入框</a>")
           "<p id='connection' role='status'></p><section data-live data-version='" (version html) "'>"
           html "</section>"
           (if read-only?
             "<p>这个会话只读，不能发送消息。</p>"
             (str "<form action='" (escape (thread-url id)) "' method='post'>"
                  "<label for='text'>给 Agent 发消息</label><textarea id='text' name='text' rows='3' "
                  "required></textarea><button>发送</button></form>"))
           "<script src='/lite/live.js' defer></script>"))))

(defn- first-value [flow]
  (m/reduce (fn [_ value] (reduced value)) nil flow))

(defn- updates-task [id flow seen]
  (m/race (m/sleep 12000 nil)
    (m/sp
      (or (m/? (first-value
                 (m/eduction (keep (fn [session]
                                     (let [html (transcript id session) tag (version html)]
                                       (when (not= seen tag) [tag html]))))
                   (m/eduction (drop 1) (m/reductions state/ingest-session nil flow)))))
          ;; A terminated signal with no change must not make clients spin.
          (m/? (m/sleep 12000 nil))))))

(defn- failure [accounts request id error error-response]
  (let [{:keys [status]} (error-response error)
        retry? (= "/lite/retry" (:uri request))]
    (if (and (= 401 status) (= "/lite" (:uri request)))
      (login-page accounts)
      (page status
        (str "<h2>" (case status
                      404 "找不到这个会话"
                      403 "请求被拒绝"
                      409 (if retry? "该轮当前无法重试" "这个会话暂时无法接受提交")
                      429 "会话队列已满"
                      (cond retry? "未能确认重试"
                            (= :post (:request-method request)) "未能确认发送"
                            :else "无法读取会话"))
             "</h2>"
             (when (= :post (:request-method request))
               (if retry?
                 "<p>请返回会话查看该轮的最新状态。</p>"
                 "<p>请先回会话检查消息是否已出现，再决定是否重发。</p>"))
             (when (seq id) (str "<a href='" (escape (thread-url id)) "'>返回会话</a>")))))))

(defn handler [{:keys [accounts product]} {:keys [uri request-method query-string] :as request}
               respond error-response]
  (let [thread (volatile! nil)
        fail #(respond (failure accounts request @thread % error-response))]
    (try
      (case [request-method uri]
        [:get "/lite/live.js"]
        (respond {:status 200 :headers {"content-type" "text/javascript; charset=utf-8"
                                        "cache-control" "no-cache"
                                        "x-content-type-options" "nosniff"}
                  :body live-script})

        [:post "/lite/sign-in"] (respond (signed-in-link-request accounts request))

        (let [uid (:user_id (account/browser-identity! accounts request))
              id (when (seq query-string) (get (codec/form-decode-map query-string) "thread"))
              _ (when (and (some? id) (or (not (string? id)) (str/blank? id)))
                  (throw (ex-info "Invalid thread" {:status 400 :code :invalid_request})))
              _ (vreset! thread id)
              flow (fn [resource params] ((:flow-for product) uid [:lite resource params]))
              task! (fn [task success]
                      (task #(let [result (try (success %) (catch Exception e (failure accounts request id e error-response)))]
                               (respond result))
                            fail))]
          (case [request-method uri]
            [:get "/lite"]
            (if id
              (let [{:keys [summary]} ((:metadata! product) uid id)]
                (task! (first-value (flow :agent/session {:session-id id})) #(thread-page id summary %)))
              (task! (first-value (flow :session/index {})) index-page))

            [:get "/lite/updates"]
            (if id
              (let [seen (get-in request [:headers "x-lite-version"])]
                (task! (updates-task id (flow :agent/session {:session-id id}) seen)
                       (fn [[tag html]]
                         (account/browser-identity! accounts request)
                         (if html
                           {:status 200 :headers {"content-type" "text/html; charset=utf-8"
                                                  "cache-control" "no-store" "x-lite-version" tag} :body html}
                           {:status 204 :headers {"cache-control" "no-store"}}))))
              (respond (page 400 "<h2>请选择会话</h2>")))

            [:post "/lite"]
            (do (account/require-origin! accounts request)
                (let [text (get (form request) "text")]
                  (if (and id (string? text) (not (str/blank? text)))
                    (task! ((:submit-task product) uid id {:text text})
                           (fn [_] {:status 303 :headers {"location" (thread-url id)
                                                         "cache-control" "no-store"}}))
                    (respond (page 400 "<h2>请选择会话并填写消息</h2>")))))

            [:post "/lite/retry"]
            (do (account/require-origin! accounts request)
                (let [{:strs [turn_id round_id]} (form request)
                      turn (when (string? turn_id) (parse-long turn_id))
                      round (when (string? round_id) (parse-long round_id))]
                  (if (and id turn round (<= 0 turn) (<= 0 round))
                    (task! ((:retry-task product) uid id turn round)
                           (fn [_] {:status 303 :headers {"location" (thread-url id)
                                                         "cache-control" "no-store"}}))
                    (respond (page 400 "<h2>请选择要重试的轮次</h2>")))))

            (respond (page 405 "<h2>不支持这个请求</h2>")))))
      (catch IllegalArgumentException _ (respond (page 400 "<h2>请求格式不正确</h2>")))
      (catch Exception e (fail e)))))
