# RestPro Messages — starter project

This is an initial Android project scaffold, separate from RestPro Caller.

## Current scope
- Requests the Android RECEIVE_SMS runtime permission.
- Receives SMS_RECEIVED broadcasts without becoming the default SMS app.
- Includes initial parsing rules based on the Vodafone Cash and InstaPay examples supplied in the conversation.
- Recognized messages are currently logged only. Local persistence, reliable retry/sync, desktop API integration, production UI, and broader format validation are NOT implemented yet.

## Important
- Test with real message samples from each provider before relying on automatic financial recording.
- The InstaPay parser deliberately requires a transaction reference. The exact message format needs more real samples to avoid false positives.
- The app does not send SMS, reply to messages, or access contacts.
- Android / Google Play distribution rules for SMS permissions must be reviewed before public release.

## Build
Open `RestProMessages-Android` in Android Studio with JDK 17, or run:
`gradle assembleDebug`
