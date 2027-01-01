# ALU branding and upstream-name policy

ALU Keyboard is the downstream project name and the only product name to use in new project work.

## Required naming

- Product name: **ALU Keyboard**
- Bangla product name: **আলু কিবোর্ড**
- Replace inherited product-brand mentions in new UI, documentation, app labels, screenshots, assets and code identifiers with ALU / আলু when doing so does not break compatibility.

## Narrow exceptions

Retain the upstream name **Jolpai Keyboard** only where it is strictly necessary to:
1. identify the original upstream project and author;
2. preserve copyright, Apache-2.0 licence, NOTICE and third-party attribution;
3. identify inherited package/class/database identifiers until a complete, tested migration replaces them safely; or
4. describe historical upstream facts accurately.

Do not use the upstream name as ALU's product name, app label, feature label, marketing name or new documentation heading.

## Refactor safety

Package names, Android application IDs, database names, cryptographic aliases, backup formats, updater URLs and release identifiers must not be changed by blind text replacement. Migrate these deliberately with compatibility handling and build/tests. Until that refactor is completed, document the remaining inherited identifiers rather than pretending the rename is complete.
