# RestPro Messages transfer sync contract

Android sends incoming transfers only to the RestPro desktop host.

## Pairing inputs
- `server_url`: RestPro computer address and port, for example `https://192.168.1.10:8765`.
- `pairing_code`: the 8-digit code displayed by RestPro Desktop.
- Android sends the code in the `X-RestPro-Pairing-Code` request header. Desktop must validate it against the active, unexpired pairing session before accepting a transfer. Never treat the presence of an 8-digit value as proof of pairing.

## Transfer endpoint
`POST /api/messages/transfers`

The endpoint must:
1. Validate the pairing code and reject expired or invalid codes (401/403).
2. Validate provider (`VODAFONE_CASH` or `INSTAPAY`) and transfer fields.
3. Accept incoming transactions only.
4. Persist durably and enforce idempotency on `provider + transactionId`.
5. Return 2xx only after persistence succeeds or a duplicate is confirmed stored.

Payload: `provider`, `amount`, `currency`, `senderPhone`, `senderName`, `walletNumber`, `balance`, `transactionDate`, `transactionTime`, `transactionId`, `rawMessage`, `receivedAt`.

Android marks a record synced only after 2xx. Network failures and non-2xx responses remain pending and are retried. The Desktop pairing service and transfer endpoint must be implemented before end-to-end sync is operational.

## Android UI behavior
The dashboard is dedicated to transfer monitoring only. InstaPay and Vodafone Cash are shown as the provider label on each individual transfer; totals and the main transfer ledger remain unified. No order statistics are shown in the Messages app.
