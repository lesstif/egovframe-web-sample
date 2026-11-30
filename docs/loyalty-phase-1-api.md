# Phase 1 loyalty API

The application has two JSON reads:

| Method and path | Response |
| --- | --- |
| `GET /loyalty/balance.do` | `{"balance":459}` |
| `GET /loyalty/ledger.do` | `{"entries":[{"orderId":"…","type":"EARN","points":459,"reason":"ORDER_PAID","occurredAt":"2026-11-30T06:00:00Z"}]}` |

Both resolve the customer by the verified bearer token's `sub` and `customers.auth_subject`. They do not accept a customer selector or request body. Missing or rejected credentials return `401`. An unmapped subject or an attempted customer override returns `403`. Responses are not cacheable.

The balance is an exact JSON integer, even above the signed 64-bit range. Use a JSON parser that preserves large integers if you need their exact value.

## Local runtime verification

There is no bundled account, token issuer, login endpoint, or signing secret. With no verifier configured, the endpoints reject bearer tokens. To use independently issued JWTs with the sample, supply all three settings to the application environment:

- `LOYALTY_JWT_HS256_KEY`: Base64-encoded random key of at least 32 bytes, dedicated to these loyalty tokens. Keep it out of source control and logs.
- `LOYALTY_JWT_ISSUER`: exact expected `iss`.
- `LOYALTY_JWT_AUDIENCE`: expected `aud` value.

The verifier only accepts HS256 signatures, requires a nonempty `sub` and an unexpired `exp`, and enforces `nbf` when present. For tests, register a `CustomerTokenVerifier` bean that returns fixture subjects from known test tokens.

## Server-only commerce

`CommerceOrderService` acts on a server-provisioned order by ID and takes its customer and money values from the order record. The sample has no payment implementation and no HTTP order or event ingress. Tests provide a `PaymentProvider`.

Paid, cancelled and refunded commands register an event and update the order and ledger in one transaction. Retrying the same command returns the original event. `redeliver(eventId)` uses its durable receipt and does not repeat ledger or payment writes; a not-yet-registered ID can be retried after commit. A terminal command made before payment is processed changes nothing and can be retried after payment. This does not add a checkout or redemption API.

The order transaction cannot roll back a successful payment provider call. If the order transaction aborts, retrying the command may call the provider again. A `PaymentProvider` must deduplicate using `(operation, orderId)` independently of that transaction, even across retries. Charge and refund are separate operations; cancellation and full refund share the refund operation. A retry with the same amount returns success without moving money again. A conflicting amount must be rejected without moving money. For example, the refundable amount could change if the customer's point balance changes before a refund retry. Idempotency prevents duplicate payment effects; reconciling a provider success without a matching database commit is outside this sample.
