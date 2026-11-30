# Commerce events and customer identity

This document belongs to `docs/loyalty-points-contract.md`.
It defines the trusted commerce events and the customer identity mapping for the loyalty points work.

**Status:** decided by the product owner. This repository is a sample commerce service. There is no external commerce system and no external identity system. If something that this document needs does not exist in the repository, build a minimal version in this repository.

---

## 1. Trust model

- The `orders` table in this repository is the source of truth for an order. Only the server writes to it.
- Commerce events are internal. Only the order service produces them. No public endpoint accepts them. A client cannot send an event.
- The order service writes the event in the same database transaction as the order state change (outbox pattern, or an in-process call inside the transaction).
- All amounts in an event come from the server-side order record. Never use an amount from a client request.
- Payment is behind an interface. Use a fake payment provider for tests. A real payment provider is out of scope.

## 2. Order states

`CREATED` → `PAID` → `CANCELLED` or `REFUNDED`

- An order has one terminal state only: `CANCELLED` or `REFUNDED`.
- Cancel and refund are always for the full order. A partial refund is out of scope.

## 3. Events

**Fields in every event**

| Field | Type | Rule |
|---|---|---|
| `event_id` | UUID | Unique. This is the idempotency key. |
| `event_type` | string | `order.paid`, `order.cancelled` or `order.refunded` |
| `occurred_at` | timestamp | UTC, ISO 8601 |
| `order_id` | UUID | Primary key of the order |
| `customer_id` | UUID | Primary key of the customer (see section 5) |
| `currency` | string | Always `KRW` |

**`order.paid`: more fields**

| Field | Type | Rule |
|---|---|---|
| `item_amount` | integer | Total of the items after discounts. Does not include the shipping fee. |
| `shipping_fee` | integer | 0 or more |
| `points_redeemed` | integer | 0 or more. Not more than `item_amount`. |
| `paid_amount` | integer | `item_amount` minus `points_redeemed`. This is the base for earned points. |

The money that the customer pays is `paid_amount` plus `shipping_fee`.

Example:

```json
{
  "event_id": "6f1c2a0e-5b7d-4e2a-9c1f-0a1b2c3d4e5f",
  "event_type": "order.paid",
  "occurred_at": "2026-11-30T06:00:00Z",
  "order_id": "0b9e7c64-1d2f-4a3b-8c5d-6e7f8091a2b3",
  "customer_id": "c1a2b3c4-d5e6-4f70-8a9b-0c1d2e3f4a5b",
  "currency": "KRW",
  "item_amount": 50000,
  "shipping_fee": 3000,
  "points_redeemed": 10000,
  "paid_amount": 40000
}
```

Result: the customer earns 400 points (1% of 40,000). The customer pays 43,000 KRW.

**`order.cancelled` and `order.refunded`: more fields**

| Field | Type | Rule |
|---|---|---|
| `reason` | string | Free text |
| `points_shortfall` | integer | 0 or more. See section 4. |
| `refund_amount` | integer | `paid_amount` plus `shipping_fee` minus `points_shortfall` |

**Delivery rules**

- Delivery is at least once. The same event can arrive two times. The loyalty code must give the same result (use `event_id`).
- One order has not more than one `EARN` entry. Enforce this in the database.
- If `order.cancelled` or `order.refunded` arrives before `order.paid` is processed, do not process it. Try again later.

## 4. Cancel and refund sequence

The order service does these steps in one transaction:

1. It asks the loyalty code to reverse the points of the order.
2. The loyalty code returns the points that were redeemed on that order.
3. The loyalty code removes the points that were earned on that order, up to the current balance.
4. If the balance is too low, the difference is the `points_shortfall`. The loyalty code returns this number.
5. The order service calculates `refund_amount`, changes the order state and writes the event.

The balance stays 0 or more.

Example: order A has `paid_amount` 40,000 and `shipping_fee` 0, and it earned 400 points. The balance is 100 when order A is refunded. Result: a `REVERSAL` of 100 points, balance 0, `points_shortfall` 300, `refund_amount` 39,700.

## 5. Customer identity mapping

- `customer_id` is the primary key of the `customers` table. It is a UUID and it does not change.
- The ledger refers to a customer by `customer_id` only.
- An API request carries a bearer token. The `sub` claim of the token identifies the user.
- The column `customers.auth_subject` holds the `sub` value. It is unique. One `sub` maps to one customer.
- The server gets `customer_id` from the token only. Never read `customer_id` from the request body, the query string or the path.
- If a request asks for the data of another customer, return an authorization error (403).
- If the repository has authentication, use its user ID as `auth_subject`. If it does not, build a minimal token check behind an interface, with a fake identity provider for tests.

**Out of scope:** guest checkout (a guest earns no points), merging two accounts, deleting a customer.

## 6. What the tests must show

- An `order.paid` event from the order service gives the correct `EARN` entry.
- The same event two times gives one `EARN` entry.
- No public endpoint accepts a commerce event.
- A request with the token of customer A cannot read the balance or the ledger of customer B.
- The example in section 4 passes.
