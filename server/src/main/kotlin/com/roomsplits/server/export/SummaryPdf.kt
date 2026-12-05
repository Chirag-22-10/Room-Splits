package com.roomsplits.server.export

import com.roomsplits.shared.balance.GroupBalances
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.Settlement
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import kotlinx.datetime.LocalDate
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDType0Font
import java.io.ByteArrayOutputStream
import kotlin.math.abs

/**
 * A printable A4 summary of a group: everyone's balance, the payments that would settle it, and every expense
 * and payment. Text uses an embedded Noto Sans (so ₹, € and accented names print); anything the font can't
 * draw falls back to the currency code or "?" rather than failing.
 */
object SummaryPdf {
    fun render(
        group: Group,
        expenses: List<Expense>,
        settlements: List<Settlement>,
        balances: GroupBalances,
        generatedOn: LocalDate,
    ): ByteArray = PDDocument().use { document ->
        val regular = loadFont(document, "NotoSans-Regular.ttf")
        val bold = loadFont(document, "NotoSans-Bold.ttf")
        val writer = Writer(document, regular, bold)
        val name = { id: String -> group.members.firstOrNull { it.id == id }?.name ?: "Former member" }

        writer.title(group.name)
        writer.line(
            "${group.type.label} · ${group.members.size} people · summary from ${format(generatedOn)}",
            muted = true,
        )
        writer.gap(14f)

        writer.heading("Balances")
        if (balances.isSettled) writer.line("Everyone is settled up.")
        group.members.forEach { member ->
            val nets = balances.netsFor(member.id)
            // Each currency keeps its own direction: someone can get back rupees and owe baht.
            val gets = nets.filterValues { it > 0 }.entries.joinToString(" + ") { writer.money(it.value, it.key) }
            val owes = nets.filterValues { it < 0 }.entries.joinToString(" + ") { writer.money(abs(it.value), it.key) }
            val text = listOfNotNull(
                gets.takeIf { it.isNotEmpty() }?.let { "gets back $it" },
                owes.takeIf { it.isNotEmpty() }?.let { "owes $it" },
            ).joinToString(" · ").ifEmpty { "settled up" }
            writer.row(member.name, text)
        }
        writer.gap(10f)

        if (balances.debts.isNotEmpty()) {
            writer.heading("To settle up")
            balances.debts.forEach { debt ->
                writer.row("${name(debt.from)} pays ${name(debt.to)}", writer.money(debt.amount, debt.currency))
            }
            writer.gap(10f)
        }

        writer.heading("Expenses and payments")
        val totals = linkedMapOf<String, Long>()
        val entries = expenses.map { expense ->
            totals[expense.currency] = (totals[expense.currency] ?: 0) + expense.amount
            val payers = expense.payers.joinToString(", ") { name(it.memberId) }
            Triple(
                expense.date,
                "${expense.description} — paid by $payers",
                writer.money(expense.amount, expense.currency),
            )
        } + settlements.map { payment ->
            Triple(
                payment.date,
                "Payment: ${name(payment.fromMemberId)} paid ${name(payment.toMemberId)}",
                writer.money(payment.amount, payment.currency),
            )
        }
        if (entries.isEmpty()) writer.line("No expenses yet.")
        entries.sortedBy { it.first }.forEach { (date, text, amount) -> writer.row("${format(date)}   $text", amount) }
        writer.gap(10f)
        totals.forEach { (currency, total) ->
            writer.row("Total spent in $currency", writer.money(total, currency), bold = true)
        }

        writer.finish()
        ByteArrayOutputStream().also(document::save).toByteArray()
    }

    /** "5 Dec 2026" */
    private fun format(date: LocalDate): String {
        val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        return "${date.day} ${months[date.month.ordinal]} ${date.year}"
    }

    private fun loadFont(document: PDDocument, file: String): PDType0Font =
        SummaryPdf::class.java.getResourceAsStream("/fonts/$file").use { stream ->
            PDType0Font.load(document, requireNotNull(stream) { "Missing font $file" })
        }

    /** Lays out text top to bottom, starting new pages as needed and numbering them at the end. */
    private class Writer(
        private val document: PDDocument,
        private val regular: PDType0Font,
        private val bold: PDType0Font,
    ) {
        private val pageSize = PDRectangle.A4
        private val margin = 48f
        private var page = PDPage(pageSize)
        private var stream: PDPageContentStream
        private var y = 0f

        init {
            document.addPage(page)
            stream = PDPageContentStream(document, page)
            y = pageSize.height - margin
        }

        fun title(text: String) = write(text, bold, 20f, margin, advance = 28f)

        fun heading(text: String) = write(text, bold, 13f, margin, advance = 20f)

        fun line(text: String, muted: Boolean = false) = write(text, regular, 10f, margin, advance = 15f, muted = muted)

        fun gap(height: Float) {
            y -= height
        }

        /** Label on the left (wrapped if long), value right-aligned on the first line. */
        fun row(label: String, value: String, bold: Boolean = false) {
            val font = if (bold) this.bold else regular
            val size = 10f
            val valueWidth = width(value, font, size)
            val lines = wrap(safe(label, font), font, size, pageSize.width - 2 * margin - valueWidth - 16f)
            ensureSpace(15f * lines.size)
            write(value, font, size, pageSize.width - margin - valueWidth, advance = 0f)
            lines.forEach { write(it, font, size, margin, advance = 15f) }
        }

        /** "₹1,250.00", or "THB 400.00" when the font has no symbol for the currency. */
        fun money(minor: Long, currency: String): String {
            val pretty = MoneyFormat.display(Money(minor, currency))
            return if (canDraw(
                    pretty,
                    regular,
                )
            ) {
                pretty
            } else {
                "$currency ${MoneyFormat.display(Money(minor, currency), showSymbol = false)}"
            }
        }

        fun finish() {
            stream.close()
            val pages = document.numberOfPages
            document.pages.forEachIndexed { index, p ->
                PDPageContentStream(document, p, PDPageContentStream.AppendMode.APPEND, true).use { footer ->
                    val text = "Room Splits · page ${index + 1} of $pages"
                    footer.beginText()
                    footer.setFont(regular, 8f)
                    footer.setNonStrokingColor(0.45f, 0.45f, 0.45f)
                    footer.newLineAtOffset(pageSize.width - margin - width(text, regular, 8f), margin / 2)
                    footer.showText(text)
                    footer.endText()
                }
            }
        }

        private fun write(
            text: String,
            font: PDType0Font,
            size: Float,
            x: Float,
            advance: Float,
            muted: Boolean = false,
        ) {
            if (advance > 0) ensureSpace(advance)
            stream.beginText()
            stream.setFont(font, size)
            if (muted) stream.setNonStrokingColor(0.4f, 0.4f, 0.4f) else stream.setNonStrokingColor(0.1f, 0.1f, 0.1f)
            stream.newLineAtOffset(x, y - size)
            stream.showText(safe(text, font))
            stream.endText()
            y -= advance
        }

        private fun ensureSpace(height: Float) {
            if (y - height >= margin) return
            stream.close()
            page = PDPage(pageSize)
            document.addPage(page)
            stream = PDPageContentStream(document, page)
            y = pageSize.height - margin
        }

        private fun wrap(text: String, font: PDType0Font, size: Float, maxWidth: Float): List<String> {
            val lines = mutableListOf<String>()
            var current = ""
            for (word in text.split(' ')) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (width(candidate, font, size) <= maxWidth || current.isEmpty()) {
                    current = candidate
                } else {
                    lines += current
                    current = word
                }
            }
            if (current.isNotEmpty()) lines += current
            return lines.ifEmpty { listOf("") }
        }

        private fun width(text: String, font: PDType0Font, size: Float) =
            font.getStringWidth(safe(text, font)) / 1000f * size

        private fun canDraw(text: String, font: PDType0Font) = runCatching { font.encode(text) }.isSuccess

        /** Replaces characters the font can't draw (e.g. Devanagari in Noto Sans) with "?". */
        private fun safe(text: String, font: PDType0Font): String {
            if (canDraw(text, font)) return text
            return buildString {
                var i = 0
                while (i < text.length) {
                    val cp = text.codePointAt(i)
                    val ch = String(Character.toChars(cp))
                    append(if (canDraw(ch, font)) ch else "?")
                    i += Character.charCount(cp)
                }
            }
        }
    }
}
