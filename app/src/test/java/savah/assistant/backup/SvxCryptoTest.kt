package savah.assistant.backup

import org.junit.Assert.*
import org.junit.Test

class SvxCryptoTest {
    private val plain = Fixtures.bytes("valid_plain.svx")
    private val pw = "correct horse battery".toCharArray()

    @Test fun `round trip`() {
        val enc = SvxCrypto.encrypt(plain, pw, iterations = 100_000)
        assertTrue(SvxCrypto.isEncrypted(enc))
        assertArrayEquals(plain, SvxCrypto.decrypt(enc, pw))
        assertEquals(3, SvxCodec.read(SvxCrypto.decrypt(enc, pw)).flows.size)
    }

    @Test fun `password and content do not appear in the file`() {
        val enc = String(SvxCrypto.encrypt(plain, pw, iterations = 100_000), Charsets.ISO_8859_1)
        assertFalse(enc.contains("correct horse")); assertFalse(enc.contains("flow-1")); assertFalse(enc.contains("manifest"))
    }

    @Test fun `decrypts the fixture made by the reference implementation`() = assertArrayEquals(plain, SvxCrypto.decrypt(Fixtures.bytes("valid_encrypted.svx"), pw))

    @Test fun `wrong password is refused`() = expectCode(BackupException.Code.WRONG_PASSWORD) { SvxCrypto.decrypt(Fixtures.bytes("valid_encrypted.svx"), "nope nope nope".toCharArray()) }
    @Test fun `empty password asks for one`() = expectCode(BackupException.Code.NEEDS_PASSWORD) { SvxCrypto.decrypt(Fixtures.bytes("valid_encrypted.svx"), CharArray(0)) }

    @Test fun `flipped ciphertext bit is detected`() {
        val enc = SvxCrypto.encrypt(plain, pw, iterations = 100_000); enc[enc.size - 5] = (enc[enc.size - 5].toInt() xor 1).toByte()
        expectCode(BackupException.Code.WRONG_PASSWORD) { SvxCrypto.decrypt(enc, pw) }
    }

    @Test fun `altered header is detected`() {
        val enc = SvxCrypto.encrypt(plain, pw, iterations = 100_000); enc[30] = (enc[30].toInt() xor 1).toByte()
        expectCode(BackupException.Code.WRONG_PASSWORD) { SvxCrypto.decrypt(enc, pw) }
    }

    @Test fun `absurd iteration count is refused without doing the work`() {
        val enc = SvxCrypto.encrypt(plain, pw, iterations = 100_000)
        java.nio.ByteBuffer.wrap(enc).putInt(6, 2_000_000_000)
        expectCode(BackupException.Code.CORRUPTED) { SvxCrypto.decrypt(enc, pw) }
    }

    @Test fun `a newer envelope version is refused`() {
        val enc = SvxCrypto.encrypt(plain, pw, iterations = 100_000); enc[4] = 9
        expectCode(BackupException.Code.UNSUPPORTED_VERSION) { SvxCrypto.decrypt(enc, pw) }
    }

    @Test fun `two encryptions of the same data differ`() =
        assertFalse(SvxCrypto.encrypt(plain, pw, 100_000).contentEquals(SvxCrypto.encrypt(plain, pw, 100_000)))
}
