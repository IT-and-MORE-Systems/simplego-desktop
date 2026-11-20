package chat.simplex.common.simplego.activation

// SimpleGo activation and update files (.sxact), format version 1. The specification is the
// format document of the Admin app (activation-file-format.md, version 1 with the amendments of
// 2026-11-19 23:10); section numbers in this package refer to it.
//
// The core is pure Kotlin on the JVM, shared by Android and the desktop: no platform API, no UI,
// no files, no preferences, no chat core and no logging. Codes, keys, passwords and plaintext are
// never put into a message, a detail or a toString.

/** Why a file or a code is refused. [code] is the stable name used by the test vectors. */
enum class RefusalReason(val code: String) {
  TOO_LARGE("too_large"),
  LENGTH_MISMATCH("length_mismatch"),
  BAD_MAGIC("bad_magic"),
  UNSUPPORTED_VERSION("unsupported_version"),
  UNKNOWN_KDF_ALG("unknown_kdf_alg"),
  UNKNOWN_AEAD_ALG("unknown_aead_alg"),
  UNKNOWN_SIG_ALG("unknown_sig_alg"),
  KDF_PARAMS_OUT_OF_BOUNDS("kdf_params_out_of_bounds"),
  UNKNOWN_KEY("unknown_key"),
  BAD_SIGNATURE("bad_signature"),
  NOT_AN_ACTIVATION_FILE("not_an_activation_file"),
  NOT_AN_UPDATE_FILE("not_an_update_file"),
  BAD_CODE("bad_code"),
  WRONG_CODE("wrong_code"),
  WRONG_UPDATE_KEY("wrong_update_key"),
  DECRYPT_FAILED("decrypt_failed"),
  BAD_PAYLOAD("bad_payload"),
  KIND_MISMATCH("kind_mismatch"),
  NETWORK_MODE_RULE("network_mode_rule"),
  DEVICE_CLASS_MISMATCH("device_class_mismatch"),
  CUSTOMER_MISMATCH("customer_mismatch"),
  REPLAYED_SEQUENCE("replayed_sequence");

  companion object {
    fun fromCode(code: String): RefusalReason? = entries.firstOrNull { it.code == code }
  }
}

sealed class ActivationResult<out T> {
  class Success<out T>(val value: T) : ActivationResult<T>() {
    override fun toString(): String = "Success"
  }

  /** [detail] says which check failed in plain English; it never contains a secret. */
  class Refused(val reason: RefusalReason, val detail: String) : ActivationResult<Nothing>() {
    override fun toString(): String = "Refused(${reason.code}: $detail)"
  }
}

// Without a stack trace: a refusal is an expected outcome, not an error.
internal class ActivationRefusal(val reason: RefusalReason, detail: String? = null) :
  Exception(detail ?: reason.code, null, false, false)

internal inline fun <T> refusalsAsResult(block: () -> T): ActivationResult<T> =
  try {
    ActivationResult.Success(block())
  } catch (e: ActivationRefusal) {
    ActivationResult.Refused(e.reason, e.message ?: e.reason.code)
  }
