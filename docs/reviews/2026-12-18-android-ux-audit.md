# Zen Android UX audit · 18 December 2026

The audit covers the phone app from choosing a practice to reviewing it. It preserves the existing audio, calibration, scheduling and recording behavior.

| Flow | Finding and change |
| --- | --- |
| Home | The Zen mark hid the route to Studio. It now carries the Studio label. Switching between Sit and Tonight starts at the top of the new face. |
| Readiness | Warnings became unreadable beside their actions at 200% text. Actions now sit below the message. Exact alarms and volume open Android settings directly, with Zen settings as a fallback. |
| Studio and editor | Removed the duplicate return action during a sit and the extra step before Ground Key. Practice titles wrap, and large text gets a separate stage name field. |
| Active sit and summary | Skip and end now say to hold. Large summary values sit below their labels. |
| Tonight and sound profiles | Setup and review have distinct labels. Mode choices lead with the experience and explain the acronyms underneath. Sound profiles have the same name throughout. |
| Calibration and night | Kept black listening surfaces, explicit confirmation, placement warnings and the protected night palette. |
| Journal, recall and history | Insights is one tap away. Compare nights and both histories share an overflow menu. Empty filters describe their own entries. Recall states remain distinct. |
| Settings | Simplified the language around night light, audio scope and offline watch support. The same back control and adaptive title treatment now span the main secondary screens. |

## Verification

Reviewed screen code and navigation, ran the app, sequences, liminal and design system debug tests, and checked the Android 15 emulator at normal size and at 320 dp wide with 200% text. Rechecked the charging warning and stage name after correcting their layout. Real-device listening, haptic feel and overnight behavior still require a physical session.
