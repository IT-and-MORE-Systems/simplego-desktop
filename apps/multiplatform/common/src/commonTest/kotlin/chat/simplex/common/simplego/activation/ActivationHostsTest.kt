package chat.simplex.common.simplego.activation

import kotlin.test.*

class ActivationHostsTest {
  companion object {
    const val ONION_SMP = "testonlysmpatestonlysmpatestonlysmpatestonlysmpatesas6yd.onion"
    const val ONION_XFTP = "testonlyxftpatestonlyxftpatestonlyxftpatestonlyxftpf3iad.onion"
    const val ONION_SUPPORT = "testonlysupporttestonlysupporttestonlysupporttestonoynqd.onion"
    // Computed by the Admin app's own test from the Tor v3 specification.
    const val ONION_REFERENCE = "testonlytestonlytestonlytestonlytestonlytestonlytesf6cyd.onion"

    private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz234567"

    fun base32Encode(data: ByteArray): String {
      val out = StringBuilder()
      var acc = 0
      var bits = 0
      for (b in data) {
        acc = (acc shl 8) or (b.toInt() and 0xff)
        bits += 8
        while (bits >= 5) {
          bits -= 5
          out.append(ALPHABET[(acc shr bits) and 31])
        }
        acc = acc and ((1 shl bits) - 1)
      }
      if (bits > 0) out.append(ALPHABET[(acc shl (5 - bits)) and 31])
      return out.toString()
    }

    fun onion(publicKey: ByteArray, version: Byte = 3, checksumVersion: Byte = version): String =
      base32Encode(publicKey + OnionV3.checksum(publicKey, checksumVersion) + byteArrayOf(version)) + ".onion"
  }

  private fun refusedDetail(block: () -> Unit): String {
    val r = refusalsAsResult(block)
    assertTrue(r is ActivationResult.Refused, "expected a refusal")
    assertEquals(RefusalReason.BAD_PAYLOAD, r.reason)
    return r.detail
  }

  @Test
  fun base32Rfc4648Vectors() {
    val cases = mapOf("" to "", "my" to "f", "mzxq" to "fo", "mzxw6" to "foo", "mzxw6yq" to "foob", "mzxw6ytb" to "fooba", "mzxw6ytboi" to "foobar")
    for ((encoded, plain) in cases) {
      assertEquals(plain, String(Base32.decode(encoded)!!, Charsets.US_ASCII), encoded)
      assertEquals(encoded, base32Encode(plain.toByteArray()))
    }
    for (bad in listOf("MZXW6", "mzxw1", "mzxw8", "mzxw6===", "mzx w6", "mzxwé")) assertNull(Base32.decode(bad), bad)
  }

  @Test
  fun onionV3ChecksumAndVersion() {
    for (o in listOf(ONION_SMP, ONION_XFTP, ONION_SUPPORT, ONION_REFERENCE)) {
      assertTrue(OnionV3.isValid(o), o)
      assertTrue(OnionV3.isValid(o.uppercase()), o)
      assertEquals(HostKind.ONION, Hosts.classify(o))
    }
    val key = ByteArray(32) { (it * 13 + 5).toByte() }
    assertTrue(OnionV3.isValid(onion(key)))
    assertFalse(OnionV3.isValid(onion(key, version = 4)), "version 4 with its own checksum")
    assertFalse(OnionV3.isValid(onion(key, version = 4, checksumVersion = 3)), "version byte 4, checksum of version 3")
    // every single changed character breaks the name
    for (i in 0 until 56) {
      val chars = ONION_REFERENCE.toCharArray()
      chars[i] = if (chars[i] == 'a') 'b' else 'a'
      assertFalse(OnionV3.isValid(String(chars)), "character $i")
    }
  }

  @Test
  fun anInvalidOnionIsRefusedAndNeverClearnet() {
    val broken = ONION_REFERENCE.replaceRange(10, 11, if (ONION_REFERENCE[10] == 'a') "b" else "a")
    for (host in listOf(broken, "expyuzz4wqqyqhjn.onion", "sub.$ONION_REFERENCE", "$ONION_REFERENCE.onion", ".onion", "x.ONION")) {
      assertContains(refusedDetail { Hosts.classify(host) }, "not a valid v3 onion name", ignoreCase = false, message = host)
    }
    assertEquals(HostKind.CLEARNET, Hosts.classify("smp-a.example.invalid"))
    assertEquals(HostKind.CLEARNET, Hosts.classify("192.0.2.1"))
    assertEquals(HostKind.CLEARNET, Hosts.classify("onion.example.invalid"))
    for (host in listOf("", "bad_host.example.invalid", "höst.example.invalid", "a b", "[::1]", "host:1")) {
      refusedDetail { Hosts.classify(host) }
    }
  }

  @Test
  fun serverAddresses() {
    val s = ServerAddress.parse("smp://TEST-ONLY-FP_aa=:TESTPASS@$ONION_SMP,smp-a.example.invalid:5223", "smp")
    assertEquals("TEST-ONLY-FP_aa=", s.fingerprint)
    assertTrue(s.hasPassword)
    assertEquals(listOf(ONION_SMP, "smp-a.example.invalid"), s.hosts)
    assertEquals(listOf(HostKind.ONION, HostKind.CLEARNET), s.hostKinds)
    assertEquals(5223, s.port)
    assertNotContains(s.toString(), "TESTPASS")
    assertNotContains(s.toString(), ONION_SMP)
    assertContains(s.toString(), ":<hidden>@test...s6yd.onion,smp-...alid:5223")

    val plain = ServerAddress.parse("xftp://FP@xftp-a.example.invalid", "xftp")
    assertFalse(plain.hasPassword)
    assertNull(plain.port)
    assertEquals(listOf("xftp-a.example.invalid"), plain.hosts)

    for (bad in listOf(
      "xftp://FP@host.example.invalid", "smp:/FP@host.example.invalid", "smp://FP.host.example.invalid",
      "smp://@host.example.invalid", "smp://F.P@host.example.invalid", "smp://FP:@host.example.invalid",
      "smp://FP:pa/ss@host.example.invalid", "smp://FP:pa ss@host.example.invalid", "smp://FP:a@b@host.example.invalid",
      "smp://FP@host.example.invalid:0", "smp://FP@host.example.invalid:65536", "smp://FP@host.example.invalid:x1",
      "smp://FP@host.example.invalid:", "smp://FP@,host.example.invalid", "smp://FP@host.example.invalid,",
      "smp://FP@bad_host.example.invalid", "smp://FP@expyuzz4wqqyqhjn.onion", "smp://FP@",
    )) {
      refusedDetail { ServerAddress.parse(bad, "smp") }
    }
    assertNotContains(refusedDetail { ServerAddress.parse("smp://FP:SECRETPASS@bad_host", "smp") }, "SECRETPASS")
  }

  private fun queue(hosts: String) = "smp%3A%2F%2FTEST-ONLY-FINGERPRINT-SUPPORT%40$hosts%2FTESTONLYQUEUE%23%2F%3Fv%3D1-3%26dh%3DTEST-ONLY-DH-KEY"

  @Test
  fun supportAddressesInTheLongForms() {
    val simplex = SupportAddress.parse("simplex:/contact#/?v=2-7&smp=${queue(ONION_SUPPORT)}")
    assertEquals(listOf(listOf(ONION_SUPPORT)), simplex.queues.map { it.hosts })
    val https = SupportAddress.parse("https://link.example.invalid/contact#/?v=2-7&smp=${queue("$ONION_SUPPORT%2Csupport.example.invalid")}")
    assertEquals(listOf(listOf(ONION_SUPPORT, "support.example.invalid")), https.queues.map { it.hosts })
    // the link host is notation only; the hosts come from the smp parameter
    val viaLink = SupportAddress.parse("https://link.example.invalid/contact#/?v=2-7&smp=${queue(ONION_SUPPORT)}")
    assertEquals(listOf(HostKind.ONION), viaLink.queues.single().hostKinds)
    val two = SupportAddress.parse("simplex:/contact#/?v=2-7&smp=${queue(ONION_SUPPORT)},${queue("support.example.invalid")}&e2e=x")
    assertEquals(2, two.queues.size)
    assertEquals(listOf("support.example.invalid"), two.queues[1].hosts)
  }

  @Test
  fun shortLinksAndOtherFormsAreRefused() {
    for (link in listOf("simplex:/a#abc", "simplex:/c#abc", "https://smp.example.invalid/a#abc", "https://smp.example.invalid/c#abc?h=x")) {
      assertContains(refusedDetail { SupportAddress.parse(link) }, "short links")
    }
    for (bad in listOf(
      "", "simplex:/invitation#/?v=2-7&smp=${queue(ONION_SUPPORT)}", "simplex:/contact#/?v=2-7",
      "simplex:/contact#/?v=2-7&smp=xftp%3A%2F%2FFP%40host.example.invalid", "simplex:/contact#/?smp=${queue(ONION_SUPPORT)}%2",
      "simplex:/contact#/?smp=${queue(ONION_SUPPORT)}%zz", "simplex:/contact#/?smp=smp%3A%2F%2FFP%40h%C3", "https://bad_host/contact#/?smp=${queue(ONION_SUPPORT)}",
      "https://link.example.invalid", "https://link.example.invalid/other#/?smp=${queue(ONION_SUPPORT)}",
      "simplex:/contact#/?smp=${queue("expyuzz4wqqyqhjn.onion")}", "http://link.example.invalid/contact#/?smp=${queue(ONION_SUPPORT)}",
    )) {
      refusedDetail { SupportAddress.parse(bad) }
    }
  }

  @Test
  fun networkModeRulesPerAddress() {
    val onionOnly = listOf(HostKind.ONION)
    val clearOnly = listOf(HostKind.CLEARNET)
    val both = listOf(HostKind.ONION, HostKind.CLEARNET)
    assertNull(NetworkMode.TOR_REQUIRED.check(onionOnly))
    assertNull(NetworkMode.TOR_REQUIRED.check(both))
    assertNotNull(NetworkMode.TOR_REQUIRED.check(clearOnly))
    assertNull(NetworkMode.TOR_OPTIONAL.check(both))
    assertNotNull(NetworkMode.TOR_OPTIONAL.check(onionOnly))
    assertNotNull(NetworkMode.TOR_OPTIONAL.check(clearOnly))
    assertNull(NetworkMode.DIRECT.check(clearOnly))
    assertNull(NetworkMode.DIRECT.check(both))
    assertNotNull(NetworkMode.DIRECT.check(onionOnly))
  }

  @Test
  fun strictnessOrder() {
    assertTrue(NetworkMode.TOR_OPTIONAL.isLessStrictThan(NetworkMode.TOR_REQUIRED))
    assertTrue(NetworkMode.DIRECT.isLessStrictThan(NetworkMode.TOR_REQUIRED))
    assertTrue(NetworkMode.DIRECT.isLessStrictThan(NetworkMode.TOR_OPTIONAL))
    assertFalse(NetworkMode.TOR_REQUIRED.isLessStrictThan(NetworkMode.TOR_OPTIONAL))
    assertFalse(NetworkMode.TOR_OPTIONAL.isLessStrictThan(NetworkMode.DIRECT))
    for (m in NetworkMode.entries) assertFalse(m.isLessStrictThan(m))
  }
}
