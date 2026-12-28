# Cell：默认同步的契约与组合

从业务例子设计 Cell、划分职责和验证组合，见 [Context Free 开发指南](../../docs/architecture/context-free.md)。

项目只需引入 `poly/cell`。下面的两个 Cell 可以直接运行，无需 Missionary、Run 或存储。

```clojure
(require '[com.zihao.cell.interface :as cell])

(def subtotal
  {:id :subtotal :doc "以分为单位，按当前单价计算商品小计。"
   :requires [:unit-price]
   :schema {:input :int :output :int}
   :impl (fn [{:keys [unit-price]} quantity] (* unit-price quantity))})

(def order
  {:id :order :doc "返回含固定运费的应付金额，单位为分。"
   :schema {:input :int :output :int}
   :impl (fn [{:keys [call]} quantity]
           (cell/hint "在商品小计上加收 5 元运费。"
             (+ 500 (call :goods subtotal quantity))))})

(cell/invoke order {:unit-price 1200} 2) ; => 2900
```

`call` 的第一个参数标识本次子调用。子 Cell 从宿主提供的资源中取得自己声明的部分，父 Cell 不必转交单价。`hint` 只给读者提供意图。测试上层时，第四个参数 `{:overrides {:subtotal (fn [_ _] 800)}}` 可替换本次调用树的小计实现，仍按原契约校验。

需要异步时，项目同时引入 [cell-missionary](../cell-missionary)，用 `com.zihao.cell-missionary.interface/task` 启动声明了 `:execution :missionary/task` 的入口。它返回冷 Task，成功完成时才校验输出。父层用 `m/?` 等待异步子调用，直接使用同步子调用的值，即使该值本身是 Task。

只有显式提供 `:journal` 时，异步调用才保存进度。未完成的父任务恢复时会重新执行其中的同步代码，不应依赖它只执行一次。参见[设计约定](../../docs/decisions/cell-top-down.md)和[混合调用示例](../../prototypes/commerce-cells/src/commerce/post.clj)。
