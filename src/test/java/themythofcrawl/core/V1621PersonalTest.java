package themythofcrawl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import themythofcrawl.Speed;

/** V_16.21 (W2): what is personal is hidden, what one compares by is not. All data is made up. */
class V1621PersonalTest {
    @Test
    void fieldsWithPersonalNamesAreHiddenWhateverTheyHold() {
        for (String f : new String[] {"phone", "Phone", "PHONE", "phone2", "phoneNumber".replace("Number", ""), "customerPhone", "customer_phone", "home-address", "homeAddress", "address1", "email", "e_mail", "userEmail", "so_dien_thoai",
                "dia_chi", "cccd", "dateOfBirth".replace("dateOfBirth", "date_of_birth"), "dob", "bank_account", "accountNumber", "card_no", "taxCode", "maSoThue".replace("maSoThue", "ma_so_thue"), "user.mobile"}) {
            assertTrue(Personal.named(f), f);
            assertEquals("  \"" + f + "\": \"***\",", Personal.hide("  \"" + f + "\": \"abc xyz\","), f);
        }
        for (String f : new String[] {"id", "name", "phonebookId", "addressable", "emailVerified", "hotelId", "hotel", "motel", "robot", "status", "total", "accountId", "cardType", "adobe", "streetwear"}) {
            assertFalse(Personal.named(f), f);
            assertEquals("  \"" + f + "\": \"abc xyz\",", Personal.hide("  \"" + f + "\": \"abc xyz\","), f);
        }
    }

    @Test
    void theShapeOfTheLineStays() {
        assertEquals("    \"phone\": \"***\"", Personal.hide("    \"phone\": 912345678"));
        assertEquals("    \"phone\": null,", Personal.hide("    \"phone\": null,"), "nothing there says more than a star");
        assertEquals("    \"phone\": \"\",", Personal.hide("    \"phone\": \"\","));
        assertEquals("    \"address\": {", Personal.hide("    \"address\": {"));
        assertEquals("    \"address\": [", Personal.hide("    \"address\": ["));
        assertEquals("    \"address\": \"***\",", Personal.hide("    \"address\": \"12 \\\"Mẫu\\\", ngõ 3\","));
        assertEquals("{\"a\":1,\"phone\":\"***\",\"b\":2}", Personal.hide("{\"a\":1,\"phone\":\"0912\",\"b\":2}"));
        assertEquals("  \"address\": \"***\"", Personal.hide("  \"address\": \"mot dia chi rat dai bi cat..."), "a line that was cut");
        assertEquals("GET /api/find?phone=***&page=2 HTTP/1.1", Personal.hide("GET /api/find?phone=0912&page=2 HTTP/1.1"));
        assertEquals("name=a&address=***", Personal.hide("name=a&address=12+Mau"));
    }

    @Test
    void numbersAndMailsAreFoundInAnyText() {
        assertEquals("  \"note\": \"gọi *** nhé\"", Personal.hide("  \"note\": \"gọi 0912 345 678 nhé\""));
        assertEquals("gọi ***, hoặc ***.", Personal.hide("gọi +84 912.345.678, hoặc 0912-345-678."));
        assertEquals("  \"owner\": \"***\"", Personal.hide("  \"owner\": \"khach.hang+1@mail.example.test\""));
        assertEquals("<td>***</td>", Personal.hide("<td>02412345678</td>"));
    }

    @Test
    void whatOneComparesByStays() {
        for (String s : new String[] {"  \"id\": 1735123456789,", "  \"createdAt\": \"2026-12-26T10:11:12.123456789Z\",", "  \"uuid\": \"0a912345-6789-4abc-8def-0123456789ab\",", "  \"price\": 0.912345678901,", "  \"code\": \"DH-0912345678\",",
                "  \"total\": 1250000,", "  \"hash\": \"d00912345678ff\",", "{", "", "  \"ip\": \"10.0.0.1\",", "Content-Length: 417924", "  \"n\": 8412345678901234,", "Host: shop.example.test"}) {
            assertEquals(s, Personal.hide(s));
        }
        assertEquals(null, Personal.hide(null));
    }

    @Test
    @Speed
    void aLongLineTakesNoTime() {
        assertTimeoutPreemptively(Duration.ofSeconds(4), () -> {
            for (String part : new String[] {"a", "\"", "\"a\":\"", "0912", "0 9 ", "a@", "a.", "a=", "\\\"", "aB", "_phone", "\"phone\":", "+84 ", "a-"}) {
                Personal.hide(part.repeat(120_000 / part.length()));
                Personal.hide("\"" + part.repeat(120_000 / part.length()) + "\": 1");
                Personal.hide("\"address\": \"" + part.repeat(120_000 / part.length()));
            }
        });
    }
}
