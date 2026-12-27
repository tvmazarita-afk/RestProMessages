# RestPro Messages transfer sync contract

This is the Android client's expected desktop API contract. The desktop RestPro application must implement it before transfer synchronization can complete.

## Incoming transfer endpoint

- Method: `POST`
- Path: `/api/messages/transfers`
- Transport: HTTPS on the restaurant LAN or approved hosted endpoint.
- Content type: `application/json; charset=utf-8`

Example payload:

```json
{
  "provider": "VODAFONE_CASH",
  "amount": "700",
  "currency": "EGP",
  "senderPhone": "01000000000",
  "senderName": "Sender Name",
  "walletNumber": "01000000001",
  "balance": "1435.23",
  "transactionDate": "26-12-2024",
  "transactionTime": "00:42",
  "transactionId": "027194489939",
  "rawMessage": "original received message",
  "receivedAt": 1735173720000
}
```

The desktop must treat `transactionId` as an idempotency key and return a 2xx response only after the transfer has been durably stored or confirmed as an already-stored duplicate. Non-2xx responses cause Android WorkManager to retry. Android keeps the local row pending until it receives a 2xx response.

## Current boundary

The Android project now contains the client worker and queue. This repository does not contain the RestPro desktop server implementation, so this endpoint is a contract to implement on the desktop side; a configured URL alone does not mean the integration is live.

Order totals/status counts also require a separate authenticated desktop API and are intentionally shown as unavailable in the app until real data can be read. Do not replace these values with estimates or demo numbers.
