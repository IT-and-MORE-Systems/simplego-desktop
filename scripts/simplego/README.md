# SimpleGo secret guard

A pre-commit check of this repository. It refuses a commit that adds a secret or data of our
machines, before the commit exists. It runs locally, needs Python 3.8 or newer and nothing else.

## Install

Once per clone, from anywhere inside it (Git Bash on Windows, any shell on Linux):

```sh
sh scripts/simplego/install-secret-guard.sh
```

This writes the hook `.git/hooks/pre-commit` (it calls `scripts/simplego/secret-guard.py`) and,
the first time, `.git/info/simplego-guard-local`, seeded with this machine's user and host name.
Neither file is committed; the git configuration is not changed. An existing pre-commit hook of
another tool is not replaced.

## What it refuses

In the file names of the commit:

- `CLAUDE.local.md`, `local.properties`, `.env` files, `.build-commit`;
- anything under a `_secrets` folder;
- key files (`id_rsa`, `id_ed25519` and the like, `*.p12`, `*.pfx`, `*.jks`, `*.keystore`,
  `*.ppk`, any `*signing-key*` or `*private-key*`); a `*.pem` or `*.key` file is refused when it
  holds a private key (below), a certificate is not;
- activation files (`*.sxact`) and any file that starts with the `SXACT` magic;
- every name and folder of `.git/info/simplego-guard-local` (below).

In the added lines:

- private keys (PEM, OpenSSH, PGP, PuTTY);
- tokens (GitHub, Anthropic, OpenAI, AWS, Slack, Google, JWT, `token = "..."`, `api_key = "..."`);
- activation codes (`123456+123456`);
- passwords and passphrases written as values (`password = "..."`, `PASSWORD=...`);
- full onion addresses (56 characters);
- IPv4 addresses, except 127.x.x.x, 0.0.0.0, 255.x and the documentation ranges 192.0.2.x,
  198.51.100.x and 203.0.113.x;
- mail addresses and phone numbers (at least 8 digits);
- user folders (`C:\Users\<name>`, `/home/<name>`) and `_secrets`;
- the key id of the TEST ONLY activation key;
- every name and folder in `.git/info/simplego-guard-local` (our machines, users, servers, project
  folders and internal names), without case. A name matches as a whole word; a line written as
  `*word*` also matches inside other words and identifiers.

Findings are printed with the value masked (at most its first 4 and last 4 characters).

## When it refuses

Move the value out of the repository:

- server addresses, the support contact and the servers' keys come with the activation file;
- build secrets go into `local.properties` or the secrets folder that `local.properties` names for
  the Android build, never into a tracked file;
- tests use obviously fake values: hosts under `example.invalid`, onion names starting with
  `testonly`, documentation IP addresses, `TEST-ONLY` in keys and passwords.

A value that is meant to be public (a published public key, a documentation address) goes into
`scripts/simplego/secret-guard-allow.txt` with the reason, in the same commit:

```
# reason
value <kind> <regular expression the whole value must match>
path <kind> <file glob>
```

`<kind>` is the kind the guard printed, or `*` for every kind.

`git commit --no-verify` skips the hook. Use it only for a merge of upstream's or the phone app's
history whose findings were checked one by one, and say so in the merge's message.

## Checking the whole tree

```sh
python3 scripts/simplego/secret-guard.py --all --since v7.1.4
```

checks every tracked file that differs from upstream's tag `v7.1.4`; without `--since`, every
tracked file (upstream's files have many mail addresses and IP addresses of their own).
