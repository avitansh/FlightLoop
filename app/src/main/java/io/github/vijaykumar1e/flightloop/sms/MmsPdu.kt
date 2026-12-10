package io.github.vijaykumar1e.flightloop.sms

import java.io.ByteArrayOutputStream

/**
 * Builds the binary message for a text-only MMS (an M-Send.req, per OMA MMS Encapsulation and
 * WAP WSP). Android has no public class for this, and a group text is an MMS with several
 * recipients, so the few fields needed are written out here.
 */
object MmsPdu {
    fun sendRequest(recipients: List<String>, text: String, transactionId: String, dateSeconds: Long): ByteArray {
        val out = ByteArrayOutputStream()
        // The first three headers must come in this order.
        out.write(0x8C); out.write(0x80)                    // Message type: send request
        out.write(0x98); out.textString(transactionId)      // Transaction id
        out.write(0x8D); out.write(0x92)                    // MMS version 1.2
        out.write(0x85); out.longInteger(dateSeconds)       // Date
        out.write(0x89); out.write(0x01); out.write(0x81)   // From: the network fills in this phone's number
        for (number in recipients) {
            out.write(0x97); out.textString("$number/TYPE=PLMN")   // To: a phone number
        }
        out.write(0x8A); out.write(0x80)                    // Message class: personal
        out.write(0x8F); out.write(0x81)                    // Priority: normal
        out.write(0x86); out.write(0x81)                    // Delivery report: no
        out.write(0x90); out.write(0x81)                    // Read report: no
        out.write(0x84); out.write(0xA3)                    // Content type: multipart/mixed

        val body = text.toByteArray(Charsets.UTF_8)
        val partHeaders = ByteArrayOutputStream().apply {
            write(0x03); write(0x83); write(0x81); write(0xEA)   // text/plain; charset=utf-8
            write(0xC0); write('"'.code); write("<text>".toByteArray(Charsets.US_ASCII)); write(0)   // Content id
            write(0x8E); textString("text.txt")                  // Content location
        }.toByteArray()
        out.uintvar(1)                                      // One part
        out.uintvar(partHeaders.size)
        out.uintvar(body.size)
        out.write(partHeaders)
        out.write(body)
        return out.toByteArray()
    }

    /**
     * Reads the carrier's reply to a send request (an M-Send.conf). True when the carrier accepted
     * the message, false when it refused it, null when the reply is not one that can be read.
     */
    fun accepted(reply: ByteArray): Boolean? {
        var i = 0
        while (i < reply.size) {
            when (reply[i++].toInt() and 0xFF) {
                0x8C -> if (i >= reply.size || (reply[i++].toInt() and 0xFF) != 0x81) return null   // must be a send confirmation
                0x8D -> i++                                                                          // version
                0x98 -> { while (i < reply.size && reply[i].toInt() != 0) i++; i++ }                 // transaction id
                0x92 -> return if (i < reply.size) (reply[i].toInt() and 0xFF) == 0x80 else null     // response status: 0x80 is OK
                else -> return null
            }
        }
        return null
    }

    private fun ByteArrayOutputStream.textString(value: String) {
        write(value.toByteArray(Charsets.US_ASCII))
        write(0)
    }

    /** A length byte followed by the value's bytes, most significant first. */
    private fun ByteArrayOutputStream.longInteger(value: Long) {
        var size = 1
        while (size < 8 && value ushr (8 * size) != 0L) size++
        write(size)
        for (shift in size - 1 downTo 0) write((value ushr (8 * shift)).toInt() and 0xFF)
    }

    /** Seven bits per byte, most significant first, with the top bit set on all but the last. */
    private fun ByteArrayOutputStream.uintvar(value: Int) {
        var groups = 1
        while (value ushr (7 * groups) != 0) groups++
        for (index in groups - 1 downTo 0) {
            val bits = (value ushr (7 * index)) and 0x7F
            write(if (index > 0) bits or 0x80 else bits)
        }
    }
}
