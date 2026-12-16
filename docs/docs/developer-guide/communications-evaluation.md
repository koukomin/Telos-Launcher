<!-- coderabbit-ai-generated:v1 -->

# Phone and Messages integration evaluation

## Caller identification

Telos already offers an opt-in Greek community lookup and can delegate the Android caller ID and spam role to another installed app. The community page returned HTTP 403 from the development sandbox, so neither live availability nor the quality of its results has been established.

[tellows](https://www.tellows.com/s/about-en/tellows-api-partnership-program) advertises a partner API with live caller details and spam scores, and operates a [Greek site](https://www.tellows.gr/). It is a candidate for an official integration, but Greek API coverage, data quality, price, allowed caching, privacy terms and credentials have not been verified. A partnership would be needed before implementation; do not hardcode a credential or scrape a site to bypass its access rules.

[Truecaller](https://support.truecaller.com/support/solutions/articles/81000401463-caller-id-and-spam-protection) can provide its own caller ID interface through Android's caller ID and spam role on supported devices while Telos remains the phone app. Its [public SDK](https://docs.truecaller.com/truecaller-sdk) is presented as a user's phone number verification product, not a documented general reverse lookup API. [Twilio Caller Name](https://www.twilio.com/docs/lookup/v2-api/caller-name) documents coverage for US carrier numbers, so it does not establish Greek caller-name coverage.

Any future lookup must keep saved and hidden contacts local, require informed opt-in, label community names as suggestions, show attribution, and treat provider failure as an unknown caller. A provider must not silently become the blocking authority.

## RCS

Telos currently sends SMS and MMS and does not implement RCS. Google documents [RCS for Business](https://developers.google.com/business-communications/rcs-business-messaging) for brand-to-customer messaging. Android's [RcsUceAdapter](https://developer.android.com/reference/android/telephony/ims/RcsUceAdapter) describes capability exchange; this evaluation did not find a generally available third-party API for sending and receiving interoperable person-to-person RCS messages. [Google Messages documentation](https://support.google.com/messages/answer/7189714) also describes device and carrier availability constraints.

Before promising RCS, obtain a supported end-to-end client integration and verify licensing, carrier and device support, identity, message storage and encryption. An installed RCS app can remain the user's separate messaging option; Telos SMS encryption is a separate feature and does not implement RCS.

## Verification limits

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:68f178b1f33f418d1c24e939f4a437f5f98c3cf68257a03decea8280bd1c26c0 -->

The Android call-log deletion and MMS preparation paths have synthetic automated tests. MMS preparation now rejects the complete send if an attachment cannot be read or an image remains too large. Retrieved MMS with a truncated part or header is rejected instead of being presented as complete. These changes preserve the message draft on send failure.

Visual fidelity, real call-log provider permissions, incoming calls, dual SIM, and SMS/MMS sending and receiving require Android devices and carrier service. No compatible device was available in this sandbox. Do not mark MMS or caller ID as verified solely from unit tests.

<!-- /coderabbit-ai-generated:v1 -->
