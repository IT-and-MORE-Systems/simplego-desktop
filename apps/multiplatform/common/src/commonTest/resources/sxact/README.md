# SXACT test vectors (TEST ONLY)

Test files for the activation and update file imports of the phone app and
the desktop app. Format: SXACT version 1, as described in the Admin app
chat's `activation-file-format.md` (version 1 with the amendments of
2026-11-19 23:10).

Every file here is signed with the **TEST ONLY** key in `keys/`. Apps may
trust this key only in debug and test builds. A release build must fail if
the test key is in its trusted list. `sxprov activation issue` and
`activation update` refuse the test key, so no test file can reach a
customer.

All addresses are synthetic: onion names start with `testonly` (they are
valid v3 names with a correct checksum, but no such service exists),
clearnet hosts are under `example.invalid`, and every fingerprint, password,
queue and key says `TEST-ONLY`.

## Files

- `keys/sxact-TEST-ONLY-signing-key.pub`: the test public key (OpenSSH).
- `keys/sxact-TEST-ONLY-signing-key`: its private key, no passphrase. Used
  only by the vector generator.
- `keys/sxact-TEST-ONLY-signing-key-encrypted`: the same key with the
  passphrase `TEST-ONLY-PASSPHRASE`, for the unlock tests of `sxprov`.
- `*.sxact`: the test files.
- `vectors.json`: what each file must give.

Test key:

- public key (hex): `7e632f9ed88c102d35eb087388cdc7601b9c9f70d24bb81c921fc22d651a51d4`
- key_id (hex): `dbbf11596d8029cbde96c679267d911e`

## How to use vectors.json

`vectors` is a list. One file can appear in several entries (for example
`activation-phone.sxact` with the right code, with the code in the card's
display form, and with a wrong code). Each entry has:

- `name`: a short name for the case.
- `file`: the file in this folder.
- `kind`:
  - `activation`: run your activation import with `code` (exactly as
    typed, so your input mapping is tested too) on an app of
    `app_device_class`.
  - `update`: run your update import on an installation in the state of
    `installation`: `customer_ref`, `device_class`, the stored
    `update_key_hex` (its id `update_key_id_hex`) and `last_sequence`.
  - `any`: the file must be refused in steps 1 to 3 of the order of checks
    (structure, bounds, trusted key, signature), before any code or update
    key is used. `code` is given for apps that only have a combined
    entry point.
- `trusted_public_key_hex`: the only key in the trusted list for this test.
- `expected`: `ok`, or the reason the file must be refused.
- `expected_payload`: for `ok`, the payload your import must produce,
  field by field.
- `reason`, `note`: plain-English explanations.

After an `ok` activation the installation stores the update key and the
activation's `sequence` as its last applied sequence. After an `ok` update
it stores the new `sequence` and, if the payload carries one, the new
`update_key`.

## Refusal reasons

Your app may word its messages differently; the reason tells you at which
check the file must stop.

| Reason | Check |
|---|---|
| `too_large` | the file is larger than 64 KiB |
| `length_mismatch` | the length is not exactly 66 + ct_len + 64 (truncated, trailing bytes, wrong ct_len) |
| `bad_magic` | the first 5 bytes are not `SXACT` |
| `unsupported_version` | version is not 1 |
| `unknown_kdf_alg`, `unknown_aead_alg`, `unknown_sig_alg` | an algorithm number other than the ones of version 1 |
| `kdf_params_out_of_bounds` | Argon2id m below 65536 KiB or above 262144 KiB, t below 3 or above 10, p 0 or above 4; for an update file m, t and p not all zero |
| `unknown_key` | the key_id is not in the trusted list |
| `bad_signature` | the signature does not verify ("this file was not issued by IT & MORE Systems"); do not ask for the code |
| `bad_code` | the code is not exactly 13 valid bytes after the input mapping; refused without trying it |
| `wrong_code` | the GCM tag fails with the derived key ("the code does not match this file") |
| `wrong_update_key` | the update key id in the salt field is not the stored one ("this update is not for this installation") |
| `bad_payload` | a required field is missing or invalid (also: an invalid v3 onion name, a support short link) |
| `kind_mismatch` | the payload `kind` does not match the container's kdf_alg |
| `network_mode_rule` | an address (server or support) breaks the rule of the network mode |
| `device_class_mismatch` | the file is for the other device class |
| `customer_mismatch` | the update's `customer_ref` is not the installation's |
| `replayed_sequence` | the update's `sequence` is not greater than the last applied one |

## Regenerating

The generator is the test `src/activation/vectors.rs` in this repository.
It uses a fixed seed for salts, nonces, codes, update keys and file ids, so
regenerating gives identical bytes; `cargo test vectors` checks that the
committed files match. To write them again:

    SXACT_WRITE_VECTORS=1 cargo test vectors
