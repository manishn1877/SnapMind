# Security

* Imports: only `content:` image URIs, 40 MB and 100-megapixel limits, random private file names.
* Dangerous URL schemes are dropped; links open only after a tap on a dialog showing domain and
  warnings. Warnings are heuristics, not a safety guarantee.
* Search terms are reduced to letters and digits before building FTS queries.
* Backups are size- and version-checked and applied transactionally.
* Data relies on Android's app sandbox and device encryption. **The database and backups are not
  separately encrypted.**
* Components other than the launcher/share activity are not exported.

This repository is public: do not put vulnerability details or personal data in an issue. Use
"Report a vulnerability" on the Security tab if it is offered, or contact the owner privately. No security review has been performed.
