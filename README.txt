Ratna AI UI update (layout-only patch)

Contains:
- app/src/main/res/layout/activity_main.xml

This is an appearance/layout update only. It keeps the known existing IDs:
avatar, status, chat, input, btnMic, btnSend.
It adds btnSettings and visual navigation labels for AI Chat / AI Live / Live Voice.
Those new navigation labels are visual placeholders and are NOT wired to new features.
True live duplex voice, AI Live, and settings behavior require Kotlin implementation and API support.
Back up your current layout before applying.
