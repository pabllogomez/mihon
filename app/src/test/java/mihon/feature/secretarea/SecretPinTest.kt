package mihon.feature.secretarea

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test

class SecretPinTest {

    @Test
    fun `matches only the PIN it was made from`() {
        val stored = SecretPin.hash("4821")

        SecretPin.matches("4821", stored) shouldBe true
        SecretPin.matches("4822", stored) shouldBe false
    }

    @Test
    fun `salts every hash`() {
        SecretPin.hash("4821") shouldNotBe SecretPin.hash("4821")
    }

    @Test
    fun `accepts 4 to 8 digits`() {
        SecretPin.isValid("123") shouldBe false
        SecretPin.isValid("1234") shouldBe true
        SecretPin.isValid("12345678") shouldBe true
        SecretPin.isValid("123456789") shouldBe false
        SecretPin.isValid("12a4") shouldBe false
    }

    @Test
    fun `rejects a malformed stored hash`() {
        SecretPin.matches("1234", "") shouldBe false
    }
}
