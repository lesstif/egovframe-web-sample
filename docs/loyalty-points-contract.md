# Contract: Loyalty Points for NovaCommerce

This contract defines the work and the meaning of "done".
Each assertion has an ID. A phase is done only when all its assertions pass.

## 0. Rules for all phases

**Before you write code**

1. Read the repository. Find the order, payment, customer and checkout code.
2. Follow the conventions of the repository: language, framework, folder structure, test framework, migration tool.
3. Write a short plan for the phase. Show which agent does which lane. Wait for my approval.

**While you work**

4. Work only on the current phase. Do not start the next phase until I approve the phase report.
5. Use one branch and one pull request for each lane.
6. Write the tests for an assertion before or together with the code. Put the assertion ID in the test name (example: `P1_A3_duplicate_event_gives_points_once`).
7. Do not change code that is not related to loyalty points. If you must, stop and ask.
8. If a rule in this contract is not clear, or the repository makes it impossible, stop and ask. Do not guess.

**Business rules (all phases)**

- 1 point has a value of 1 KRW.
- Points are whole numbers. Always round down.
- The server calculates all point amounts. The server never trusts an amount from the client.
- The point balance of a customer is never less than 0.
- The ledger is append-only. Do not update or delete a ledger entry. To undo, add a new entry.

**Phase report (end of each phase)**

Give me one table: assertion ID, test name, result (pass or fail), pull request.
Then list: open questions, things you skipped and why, and risks.

**Out of scope for this contract**

Point expiry, tier calculation, admin screens, notifications, reports, partner points.

---

## Phase 1: Earn points

**Goal:** A customer earns points when an order is paid. The ledger is the source of truth.

**Lanes (run in parallel)**

| Lane | Work |
|---|---|
| Data | Ledger table and migration. Entry types: `EARN`, `REDEEM`, `REVERSAL`. Each entry has: customer, order, type, points, reason, time. |
| API | Earn logic on the "order paid" event. Reversal on cancel or refund. Endpoint to read the balance and the ledger of the current customer. |
| QA | Tests for all Phase 1 assertions. Run the full existing test suite. |

**Assertions**

- **P1-A1** When an order is paid, the customer earns 1% of the paid amount as points. The paid amount does not include the shipping fee.
  Example: paid amount 45,900 KRW gives 459 points. Paid amount 990 KRW gives 9 points.
- **P1-A2** The balance is the sum of all ledger entries of the customer.
- **P1-A3** If the same "order paid" event arrives two times, the customer earns the points one time only.
- **P1-A4** When an order is cancelled or fully refunded, a `REVERSAL` entry removes the points of that order.
- **P1-A5** A customer can read only their own balance and ledger. A request for another customer returns an authorization error.
- **P1-A6** The migration runs forward and backward without an error.
- **P1-A7** All tests that existed before this phase still pass.

---

## Phase 2: Redeem points at checkout

**Goal:** A customer can pay a part of an order with points.

**Lanes (run in parallel)**

| Lane | Work |
|---|---|
| API | Redeem logic at checkout. Return of redeemed points on cancel or refund. |
| UI | Checkout page: show the balance, an input for points to use, and the new total. |
| QA | Tests for all Phase 2 assertions, including the concurrency test. Run the full test suite. |

If the repository has no web UI, do the same behavior through the API only. Skip P2-A6 and say so in the report.

**Assertions**

- **P2-A1** At checkout, the customer can use points. The amount to pay goes down by 1 KRW for each point.
- **P2-A2** The customer cannot use more points than the balance. The customer cannot use more points than the order amount. In both cases the server rejects the request with a clear error.
- **P2-A3** The customer earns points only on the amount that was paid with money. Points that were used do not earn new points.
  Example: order 50,000 KRW, 10,000 points used, paid amount 40,000 KRW gives 400 points.
- **P2-A4** Two checkout requests of the same customer at the same time cannot use more points than the balance. After both requests, the balance is 0 or more.
- **P2-A5** When an order with redeemed points is cancelled or fully refunded, the redeemed points go back to the customer, and the earned points of that order are removed.
- **P2-A6** The checkout page shows the balance, the points to use and the new total. An invalid input shows an error message and does not submit.
- **P2-A7** All Phase 1 assertions still pass.

---

## Phase 3: VIP bonus for the sales event

**Goal:** During the sales event, VIP customers earn 1.5 times the points.

**Lanes (run in parallel)**

| Lane | Work |
|---|---|
| Data | VIP flag on the customer, if the repository has no customer tier. Do not build tier calculation. |
| API | Bonus rule and configuration of the sales event period (start time, end time, multiplier). |
| QA | Tests for all Phase 3 assertions. Run the full test suite. Run a security review of all loyalty code. |

**Assertions**

- **P3-A1** A VIP customer earns 1.5 times the points for an order that is paid inside the sales event period.
  Example: paid amount 45,900 KRW gives 459 base points and 688 points in total (459 × 1.5 = 688.5, rounded down).
- **P3-A2** A customer who is not VIP earns the normal points inside the period.
- **P3-A3** A VIP customer earns the normal points outside the period. The time of payment decides, not the time of the order.
- **P3-A4** The start time, the end time and the multiplier are configuration values. A change of these values needs no code change.
- **P3-A5** The ledger entry shows the base points, the multiplier and the reason (example: `VIP_SALE_BONUS`).
- **P3-A6** A reversal of a bonus order removes the base points and the bonus points.
- **P3-A7** The security review has no open finding of high or critical severity in the loyalty code.
- **P3-A8** All Phase 1 and Phase 2 assertions still pass.
