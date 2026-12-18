# MYRA AI Assistant — Free Voice Milestone

## Project goal
Rebuild and maintain the user's MYRA Android AI assistant as a public, free-to-download project.

## First milestone: remove the app-owned voice trial gate
- Remove the app's own 10-minute complimentary voice-session timer and its trial-expired activation screen, provided these checks are part of the user's own application code and do not bypass a third-party SDK/service license.
- Keep the voice conversation available without an app-imposed session countdown.
- Preserve the existing conversation UI and voice experience as closely as the available source permits.
- Do not claim that model-provider usage is unlimited or cost-free.

## AI providers
- Support Gemini API keys.
- Support Groq API keys.
- Let the user select/configure either provider in the app.
- Keep API keys out of source control. Use Android secure storage for user-entered keys; never commit real keys to this repository.
- Explain provider rate limits, quotas, and any costs honestly. Removing MYRA's own trial gate does not remove Gemini/Groq provider limits or charges.

## Development constraints
- Public repository; no secrets, personal credentials, or private user data.
- First priority is the voice-session limitation only. Other MYRA limitations are out of scope until this milestone is verified.
- Build and test an APK before calling the milestone complete.

## Current source status
The currently supplied MYRA v2.2.0 ZIP is a compiled Android package payload (DEX, manifest, resources, native libraries, and assets), not an Android Studio source project. The original Kotlin/Java source and Gradle project are still required to make a safe, maintainable modification. A clean-room replacement is possible, but it will not automatically preserve the existing app's UI or features.
