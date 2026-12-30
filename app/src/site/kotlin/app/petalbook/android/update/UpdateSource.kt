package app.petalbook.android.update

import java.util.Base64

/** Where the updates come from, as the build has it: updates.json. */
class UpdateSource(val address: String, val keys: List<ByteArray>, /** `stable`, or `beta` for a candidate. */ val channel: String) {
    companion object {
        fun of(address: String, keys: String, channel: String) = if (address.isEmpty()) null else UpdateSource(address, keys.split(" ").map { Base64.getDecoder().decode(it) }, channel)
    }
}
