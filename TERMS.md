# FinancePro terms of use

24 December 2026 · [Türkçe](TERMS.tr.md) · [Usage guide](README.md) · [Risks and liability](DISCLAIMER.md)

## 1. Scope

This repository provides Android source code and optional server components for a single personal budget. It supplies no hosted budget service, user account, backup storage, AI credit or commitment to continuous support. Publishing the source does not by itself give the publisher access to data in your installation.

This version includes no project-wide copyright license. Public visibility does not by itself authorize unrestricted redistribution or commercial use. These terms grant no extra rights and do not restrict rights provided by law or the [GitHub Terms of Service](https://docs.github.com/en/site-policy/github-terms/github-terms-of-service), including viewing and forking on GitHub. Third-party licenses such as the [Tabler license](app/src/main/assets/licenses/TABLER-LICENSE.txt) cover their respective components. Operators must address any separate agreements and notices their own deployments require.

## 2. Choosing an edition and server

- **Public** stores the budget on the device. If you enable review, the app can store notification previews from selected apps. You confirm whether to record an entry. There is no server restore after local data loss.
- **Personal** uses the Auth and payments servers selected at build time. Budget sync starts when you sign in. Backups can include notes, contacts, debts and attachments. Sync works independently of AI setup and message tracking.
- Before signing in to a build supplied by someone else, verify who operates its servers and what they receive. Check pending work and the last confirmed backup before switching. Use a separate installation for a different account or server.

## 3. Permissions, messages and other people’s data

Use only devices, accounts, documents and credentials you are authorized to use. Do not use the software for covert monitoring, harvesting credentials or unauthorized disclosure.

Personal has separate switches for SMS and bank notifications. **SMS tracking can process new messages from any sender.** Selecting bank apps does not restrict SMS. Unrecognized security codes and private conversations can pass the filters. Leave SMS off if you cannot accept this risk. Android permissions alone do not authorize processing or transferring someone else’s data.

## 4. Providers and costs

Review the terms, data practices and prices of your host, Google sign-in service and model provider. Your server can use the provider key and read data during processing. **Test and use** makes a real provider request. Tests, automatic processing and retries may incur charges. Manage spending limits in the provider account.

## 5. If you operate a server

This section addresses processing risks. It grants no permission to distribute software or run a service for others.

1. **Identify roles.** Assess who determines processing purposes and means, and who acts on whose behalf. The host, software author and service provider can have different roles. These terms do not displace anyone’s statutory duties.
2. **Map the data.** For each purpose identify necessary data, legal grounds, recipients and retention. Consider message senders, saved contacts, counterparties and people named in documents. Assess any special categories of personal data separately.
3. **Check transfers.** Review hosting, backups, identity services, AI processing locations, remote access and onward transfers. Establish applicable legal conditions before enabling a transfer.
4. **Inform people.** Where applicable, adapt the [KVKK notice template](KVKK.md) to the deployment and provide a request channel. If relying on explicit consent, obtain it separately from the notice. Do not rely solely on Android permissions or the repository.
5. **Control access and retention.** Limit privileges, protect traffic and records, and apply security updates. Unprocessed messages have no automatic expiry on the server. Implement workable deletion procedures for pending jobs, results, backups and logs.
6. **Prepare for incidents.** Contain unauthorized access, identify affected data, preserve necessary evidence and promptly assess applicable notification duties. Keep credentials and actual messages out of public reports.

## 6. Ending use

Turn off tracking, revoke relevant Android permissions and check the server queue. Previously accepted work can still finish. Signing out or uninstalling does not erase server data or close provider accounts. Revoke the provider credential if appropriate and address remaining copies with the operator. [Retention and deletion](PRIVACY.md#retention-and-deletion) · [Security guidance](SECURITY.md)

## 7. Applicable terms

Keep the [disclaimer](DISCLAIMER.md) and any license notices supplied with the version you use. Documentation updates do not retroactively withdraw rights validly granted for earlier versions. Mandatory law and rights that cannot be waived remain in effect.
