# 数据库 ER 说明

演示库 `analytics_demo`（MySQL 8，utf8mb4）共 4 张表、200 条订单明细，全部为**合成数据**。

```mermaid
erDiagram
    CUSTOMERS {
        bigint id PK
        varchar name
        varchar city
        datetime created_at
    }
    PRODUCTS {
        bigint id PK
        varchar name
        varchar category
        decimal price
    }
    ORDERS {
        bigint id PK
        bigint customer_id FK
        varchar status "PAID / REFUNDED / CANCELLED"
        datetime created_at
    }
    ORDER_ITEMS {
        bigint id PK
        bigint order_id FK
        bigint product_id FK
        int quantity
        decimal unit_price
    }

    CUSTOMERS ||--o{ ORDERS : "places"
    ORDERS ||--|{ ORDER_ITEMS : "contains"
    PRODUCTS ||--o{ ORDER_ITEMS : "sold as"
```

## 数据规模（seed=20251225）

| 表 | 行数 | 说明 |
|---|---:|---|
| customers | 20 | 10 个城市各 2 位客户；`客户01`–`客户20` |
| products | 20 | 数码 9 / 家居 6 / 办公 5 |
| orders | 100 | 80 PAID / 10 REFUNDED / 10 CANCELLED；2025-09 至 2025-12 |
| order_items | 200 | 每单 2 行；`quantity` 1–3；部分行有 0.90 历史折扣 |

## 关键口径

- **有效订单**：`orders.status = 'PAID'`。
- **销售额**：`SUM(order_items.quantity * order_items.unit_price)`，使用成交单价 `unit_price`，不用商品标价 `products.price`。
- **订单量**：有效订单的 `COUNT(DISTINCT orders.id)`。
- **客单价**：销售额 ÷ 有效订单量。
- **时间范围**：`orders.created_at` 左闭右开，例如 2025 年 10 月 = `[2025-10-01, 2025-11-01)`。
- **华东地区（演示口径）**：`customers.city IN ('上海','杭州','南京','苏州')`。

这些口径位于 `src/main/resources/prompts/metrics.txt`，是 Prompt 的固定上下文，也用于评测的标准 SQL。

## 索引

- `customers(city)`，`products(category)`；
- `orders(customer_id)`、`orders(status)`、`orders(created_at)`；
- `order_items(order_id)`、`order_items(product_id)`。

初始化脚本见 `db/init.sql`；可复现数据由 `db/generate_seed.py` 生成到 `db/seed.sql`。只读账号示例见 `db/create_readonly_user.sql.example`。
