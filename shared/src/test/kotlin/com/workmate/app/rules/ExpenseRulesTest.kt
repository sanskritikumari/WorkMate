package com.workmate.app.rules

import com.workmate.app.core.model.ExpenseCategory
import com.workmate.app.core.rules.ExpenseError
import com.workmate.app.core.rules.ExpenseInput
import com.workmate.app.core.rules.ExpenseRules
import com.workmate.app.core.rules.Money
import com.workmate.app.util.TestData.TODAY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseRulesTest {
    private fun input(cat: ExpenseCategory = ExpenseCategory.FOOD, paise: Long = 450_00, date: java.time.LocalDate = TODAY.minusDays(1),
                      desc: String = "Team lunch", receipt: Boolean = false) = ExpenseInput(cat, paise, date, desc, receipt)

    @Test fun `small claim without receipt is fine`() = assertTrue(ExpenseRules.validate(input(), TODAY).isEmpty())

    @Test fun `receipt is required above 500 rupees`() {
        assertTrue(ExpenseRules.validate(input(paise = 500_00), TODAY).isEmpty())
        assertTrue(ExpenseRules.validate(input(paise = 500_01), TODAY).contains(ExpenseError.ReceiptRequired))
        assertTrue(ExpenseRules.validate(input(paise = 500_01, receipt = true), TODAY).isEmpty())
    }

    @Test fun `category limits`() {
        assertTrue(ExpenseRules.validate(input(paise = 1_500_00, receipt = true), TODAY).isEmpty())
        assertTrue(ExpenseRules.validate(input(paise = 1_500_01, receipt = true), TODAY).contains(ExpenseError.OverLimit(ExpenseCategory.FOOD)))
        assertTrue(ExpenseRules.validate(input(ExpenseCategory.TRAVEL, 9_999_00, receipt = true), TODAY).isEmpty())
    }

    @Test fun `amount, date and description`() {
        val e = ExpenseRules.validate(input(paise = 0, date = TODAY.plusDays(1), desc = "taxi"), TODAY)
        assertTrue(e.containsAll(listOf(ExpenseError.AmountNotPositive, ExpenseError.FutureDate, ExpenseError.DescriptionTooShort)))
        assertTrue(ExpenseRules.validate(input(date = TODAY.minusDays(61)), TODAY).any { it is ExpenseError.TooOld })
        assertTrue(ExpenseRules.validate(input(date = TODAY.minusDays(60)), TODAY).isEmpty())
    }

    @Test fun `money is formatted with Indian digit grouping`() {
        assertEquals("₹0", Money.format(0))
        assertEquals("₹999", Money.format(999_00))
        assertEquals("₹1,000", Money.format(1_000_00))
        assertEquals("₹12,345.50", Money.format(12_345_50))
        assertEquals("₹1,23,456.05", Money.format(1_23_456_05))
        assertEquals("₹1,00,00,000", Money.format(1_00_00_000_00))
        assertEquals("-₹250", Money.format(-250_00))
        assertEquals("Food claims are limited to ₹1,500", ExpenseError.OverLimit(ExpenseCategory.FOOD).message)
    }

    @Test fun `typed amounts are parsed into paise`() {
        assertEquals(125_050L, Money.parse("1,250.5"))
        assertEquals(30_000L, Money.parse("₹ 300"))
        assertEquals(1_99L, Money.parse("1.99"))
        assertNull(Money.parse(""))
        assertNull(Money.parse("12.345"))
        assertNull(Money.parse("abc"))
        assertNull(Money.parse("-5"))
    }
}
