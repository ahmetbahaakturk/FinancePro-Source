# KVKK privacy notice template

Template version 24 December 2026 · [Türkçe](KVKK.tr.md) · [Terms of use](TERMS.md) · [Data flows](PRIVACY.md)

> [!IMPORTANT]
> This draft is incomplete. Keep actual deployment contacts and user data out of the public repository. In a separate copy, complete the bracketed fields, remove unused rows and separate the preparation notes from the notice you deliver.

## Preparation notes for operators

- Assess the scope of Turkish Law No. 6698 and each party’s actual role. The personal edition label creates no exemption. Article 28(1)(a) concerns activities limited to an individual or family members in the same household, subject to conditions including security and no disclosure to third parties. Assess hosting and model services separately.
- Establish a specific processing condition and rationale for each purpose. Assess special categories under Article 6 separately. Review domestic, international and onward transfers. Keep any flow disabled if the necessary conditions are unmet.
- Inform people at collection when obtaining data directly. For indirect collection, follow the timing in Article 6 of the information communiqué. Senders and people named in attachments may never use the app. Inform people before processing for a changed purpose.
- Provide information independently of consent. If explicit consent is required, obtain it separately. An Android permission, a switch or reading a notice cannot replace that process. Committing this document does not prove delivery.
- Test retention and deletion. Pending server messages have no automatic expiry. Promise only what your deployment can deliver. Seek legal review of your completed notice before using it.

---

## Personal data notice for [deployment name]

**Effective date and version** [Date and version]

**Data controller** [Full name or registered legal name, address and contact details]

**Representative, if any** [Identity and contact details]

**Scope** [Edition, enabled features and affected groups]

### What we collect and why

This table describes how [deployment name] obtains and uses your information and the legal grounds for each activity.

| Source and collection method | Data and purpose | Legal ground and why it applies |
| --- | --- | --- |
| Manual app entries and selected documents | Income, expenses, debts, names, notes and attachments to create and display a budget | [Provision, processing condition and rationale] |
| Android notifications automatically received from selected apps | Preview, date and any estimated amount for review on the device | [Provision, condition and rationale] |
| Google sign-in and authentication service | Verified email, user ID, session and installation details to restrict account access | [Provision, condition and rationale] |
| Automatic server sync after sign-in | Budget records, settings, reconciliation receipts, notes and files for backup and restore | [Provision, condition and rationale] |
| Enabled incoming SMS or selected app notifications | Filtered text, time, channel, source hash, merchant rules and nearby automatic entries to identify and reconcile payments | [Provision, condition and rationale for each source and model activity] |
| User-supplied AI connection and server operations | Provider credential, model selection and connection state to authorize model requests | [Provision, condition and rationale] |
| [Other sources or service logs] | [Actual fields, collection method and specific purpose] | [Provision, condition and rationale] |

[Explain the origin and scope of data obtained indirectly. A receipt uploaded by another person or a message they receive might contain your name.]

### Recipients and transfers

| Recipient or group | Data and purpose | Location, grounds and any international transfer mechanism |
| --- | --- | --- |
| [Identity provider and Auth operator] | [Account and session details for authentication] | [Countries and applicable conditions] |
| [Host, database and backup providers] | [Actual records, documents, queued messages and results for storage and recovery] | [Countries, remote access locations and conditions] |
| [Model provider, routing service and onward recipients] | [Message content, time, channel and transaction context for classification and matching] | [Countries, applicable Article 9 mechanism and safeguards] |
| [Other recipients, if any] | [Data and purpose] | [Country and grounds] |

[Describe the active flows.] SMS tracking may process messages unrelated to banking. Masked text may still identify individuals. Model requests exclude the budget archive and attachments. Personal may send these files to a server as part of a separate backup operation.

### Retention, deletion and automated decisions

- Device records and notification previews follow [period or criteria, starting event and deletion method].
- Server snapshots, copies, queues, results, access logs and credentials follow [period or criteria, method of deletion and responsible team for each].
- Copies held by external providers follow [actual retention practices and request channel].
- Automatic entries involve [effects, correction procedure and route to human review]. Disabling capture does not recall jobs already accepted by the server.

### Your rights and how to apply

Under Article 11, you may contact us to exercise the following rights.

- Ask whether we process your data, obtain information about it, learn why we use it and check whether our use serves that purpose.
- Identify third parties in Türkiye and abroad that receive your data.
- Request correction of inaccurate or incomplete data, deletion or destruction under the conditions in Article 7, and notification of those actions to recipients.
- Object to an adverse outcome based solely on automated analysis of your data and seek compensation for harm caused by unlawful processing.

Send your request to [postal address for written requests] or through [applicable electronic channels and instructions]. [Describe necessary identity checks and contact details.] Do not submit personal documents through public GitHub issues.

We resolve requests as soon as their nature permits and within 30 days at the latest. Requests are generally free. If additional costs arise, a fee may apply under the Board’s tariff. Articles 13 and 14 describe application and complaint procedures.

---

**Official sources in Turkish** · [Law No. 6698](https://www.mevzuat.gov.tr/MevzuatMetin/1.5.6698.pdf) · [Information communiqué](https://www.kvkk.gov.tr/Icerik/4132/aydinlatma-yukumlulugunun-yerine-getirilmesinde-uyulacak-usul-ve-esaslar-hakkinda-teblig) · [International transfers guide](https://www.kvkk.gov.tr/Icerik/8143/Kisisel-Verilerin-Yurt-Disina-Aktarilmasi-Rehberi)
