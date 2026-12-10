package com.workmate.app.rules

import com.workmate.app.core.rules.ReceiptParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Text shaped like real on-device OCR output: uneven spacing, phone numbers, dates, GST lines. */
class ReceiptParserTest {
    @Test fun `restaurant bill with subtotal, tax and grand total`() {
        val text = """
            SPICE GARDEN RESTAURANT
            MG Road, Bengaluru  Ph: 080-41234567
            Bill No: 4521   Date: 07/12/2026
            Paneer Tikka        1   320.00
            Butter Naan         4   200.00
            Sub Total               520.00
            CGST 2.5%                13.00
            SGST 2.5%                13.00
            Grand Total         ₹ 546.00
        """.trimIndent()
        assertEquals(546_00L, ReceiptParser.extractTotalPaise(text))
    }

    @Test fun `label and amount on separate lines`() {
        val text = "CITY CABS\nTrip 12.4 km\nTOTAL FARE\nRs. 1,284.50\nThank you"
        assertEquals(1_284_50L, ReceiptParser.extractTotalPaise(text))
    }

    @Test fun `plain total line`() {
        assertEquals(899_00L, ReceiptParser.extractTotalPaise("Broadband Nov\nTotal 899.00\nPaid by UPI"))
    }

    @Test fun `subtotal alone is used when nothing better exists`() {
        // "Sub Total" doesn't match the strong labels, but the fallback still picks the largest money amount
        assertEquals(250_75L, ReceiptParser.extractTotalPaise("Item A 100.25\nItem B 150.50\nSub Total 250.75"))
    }

    @Test fun `no label - largest currency amount, ignoring phone numbers and dates`() {
        val text = "Medical Store\nMob 9876543210\n12/11/2026\nParacetamol ₹45.00\nCough syrup ₹120.00"
        assertEquals(120_00L, ReceiptParser.extractTotalPaise(text))
    }

    @Test fun `nothing that looks like money`() {
        assertNull(ReceiptParser.extractTotalPaise("Thank you for visiting\nSee you again"))
        assertNull(ReceiptParser.extractTotalPaise(""))
    }
}
