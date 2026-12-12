package com.example.ui.util

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.model.Customer
import com.example.data.model.Job
import com.example.data.model.Payment
import com.example.data.model.UserProfile
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfInvoiceGenerator {

    private const val PAGE_WIDTH = 595   // Standard A4 width (pt @ 72 dpi)
    private const val PAGE_HEIGHT = 842  // Standard A4 height (pt @ 72 dpi)
    private const val MARGIN_X = 36f
    private const val CONTENT_RIGHT = PAGE_WIDTH - MARGIN_X // 559f
    private const val CONTENT_WIDTH = CONTENT_RIGHT - MARGIN_X // 523f
    private const val FOOTER_LIMIT_Y = 772f

    fun generateAndShareCustomerLedgerPdf(
        context: Context,
        customer: Customer,
        customerJobs: List<Job>,
        customerPayments: List<Payment>,
        userProfile: UserProfile?
    ) {
        val pdfDocument = PdfDocument()
        try {
            // Compute accurate totals matching CustomerDetailScreen
            val sortedJobs = customerJobs.sortedByDescending { it.date }
            val sortedPayments = customerPayments.sortedByDescending { it.date }

            val totalBilling = if (sortedJobs.isNotEmpty()) sortedJobs.sumOf { it.finalAmount } else customer.totalAmount
            val pendingDue = if (sortedJobs.isNotEmpty()) sortedJobs.sumOf { it.pendingAmount } else customer.pendingAmount
            val effectivePaid = maxOf(0.0, totalBilling - pendingDue)
            val isAllPaid = pendingDue <= 0.0

            val statementDate = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
            val fileDate = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
            val bizName = userProfile?.businessName?.takeIf { it.isNotBlank() && it != "My Business" }
                ?: userProfile?.name?.takeIf { it.isNotBlank() }
                ?: "Time Bill"
            val ownerName = userProfile?.name?.takeIf { it.isNotBlank() } ?: ""
            val bizMobile = userProfile?.mobile?.takeIf { it.isNotBlank() } ?: ""
            val bizAddress = userProfile?.address?.takeIf { it.isNotBlank() } ?: ""

            // Brand & semantic colors
            val headerBgColor = Color.parseColor("#0F766E")
            val accentColor = Color.parseColor("#06B6D4")
            val darkText = Color.parseColor("#0F172A")
            val bodyText = Color.parseColor("#334155")
            val mutedText = Color.parseColor("#64748B")
            val lightBg = Color.parseColor("#F8FAFC")
            val zebraBg = Color.parseColor("#F1F5F9")
            val borderColor = Color.parseColor("#CBD5E1")
            val tableHeaderBg = Color.parseColor("#0F172A")
            val totalRowBg = Color.parseColor("#E2E8F0")

            val greenText = Color.parseColor("#15803D")
            val greenBg = Color.parseColor("#DCFCE7")
            val greenBorder = Color.parseColor("#86EFAC")

            val redText = Color.parseColor("#DC2626")
            val redBg = Color.parseColor("#FEE2E2")
            val redBorder = Color.parseColor("#FCA5A5")

            val blueText = Color.parseColor("#0369A1")
            val blueBg = Color.parseColor("#E0F2FE")
            val blueBorder = Color.parseColor("#7DD3FC")

            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
            }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = borderColor
                strokeWidth = 0.8f
            }

            fun makeTextPaint(
                size: Float,
                color: Int = darkText,
                bold: Boolean = false,
                align: Paint.Align = Paint.Align.LEFT
            ): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size
                this.color = color
                typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
                textAlign = align
            }

            fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
                if (paint.measureText(text) <= maxWidth) return text
                val ellipsis = "…"
                val avail = maxWidth - paint.measureText(ellipsis)
                if (avail <= 0f) return ellipsis
                val count = paint.breakText(text, true, avail, null)
                return if (count > 0) text.substring(0, count).trimEnd() + ellipsis else ellipsis
            }

            fun wrapLines(text: String, paint: Paint, maxWidth: Float, maxLines: Int = 2): List<String> {
                val clean = text.trim()
                if (clean.isEmpty()) return listOf("-")
                if (paint.measureText(clean) <= maxWidth) return listOf(clean)

                val lines = mutableListOf<String>()
                var remaining = clean
                while (remaining.isNotEmpty() && lines.size < maxLines) {
                    if (lines.size == maxLines - 1) {
                        lines.add(ellipsize(remaining, paint, maxWidth))
                        break
                    }
                    val count = paint.breakText(remaining, true, maxWidth, null)
                    if (count <= 0) break
                    var splitAt = count
                    if (splitAt < remaining.length) {
                        val lastSpace = remaining.lastIndexOf(' ', splitAt)
                        if (lastSpace > 0) splitAt = lastSpace
                    }
                    lines.add(remaining.substring(0, splitAt).trim())
                    remaining = remaining.substring(splitAt).trim()
                }
                return lines.ifEmpty { listOf(clean) }
            }

            var pageNumber = 1
            var page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            var canvas: Canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            fun drawPageFooter(c: Canvas, pageNum: Int, showSignature: Boolean) {
                val footerTopY = 790f
                c.drawLine(MARGIN_X, footerTopY, CONTENT_RIGHT, footerTopY, linePaint)

                if (showSignature) {
                    val sigY = 776f
                    c.drawLine(410f, sigY - 14f, CONTENT_RIGHT, sigY - 14f, linePaint)
                    val sigLabel = ownerName.ifBlank { bizName }
                    c.drawText(
                        ellipsize(sigLabel, makeTextPaint(9.5f, bodyText, bold = true), 148f),
                        484f,
                        sigY,
                        makeTextPaint(9.5f, bodyText, bold = true, align = Paint.Align.CENTER)
                    )
                    c.drawText(
                        "Authorized Signatory",
                        484f,
                        sigY + 11f,
                        makeTextPaint(8f, mutedText, align = Paint.Align.CENTER)
                    )
                }

                c.drawText(
                    "Thank you for your business! • Generated via Time Bill",
                    MARGIN_X,
                    812f,
                    makeTextPaint(9f, mutedText)
                )
                c.drawText(
                    "Page $pageNum",
                    CONTENT_RIGHT,
                    812f,
                    makeTextPaint(9f, mutedText, bold = true, align = Paint.Align.RIGHT)
                )
            }

            fun startContinuationPage(): Float {
                drawPageFooter(canvas, pageNumber, showSignature = false)
                pdfDocument.finishPage(page)
                pageNumber++
                page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
                canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                // Compact Continuation Header
                fillPaint.color = headerBgColor
                canvas.drawRect(-2f, 0f, PAGE_WIDTH + 2f, 44f, fillPaint)
                fillPaint.color = accentColor
                canvas.drawRect(-2f, 44f, PAGE_WIDTH + 2f, 48f, fillPaint)

                canvas.drawText(
                    ellipsize("$bizName — Customer Statement (Contd.)", makeTextPaint(12f, Color.WHITE, bold = true), 340f),
                    MARGIN_X,
                    27f,
                    makeTextPaint(12f, Color.WHITE, bold = true)
                )
                canvas.drawText(
                    ellipsize(customer.name, makeTextPaint(11f, Color.WHITE, bold = false), 175f),
                    CONTENT_RIGHT,
                    27f,
                    makeTextPaint(11f, Color.WHITE, align = Paint.Align.RIGHT)
                )
                return 68f
            }

            // =========================================================================
            // PAGE 1 TOP HEADER BANNER
            // =========================================================================
            fillPaint.color = headerBgColor
            canvas.drawRect(-2f, 0f, PAGE_WIDTH + 2f, 108f, fillPaint)
            fillPaint.color = accentColor
            canvas.drawRect(-2f, 108f, PAGE_WIDTH + 2f, 114f, fillPaint)

            // Left: Business Info
            val bizTitlePaint = makeTextPaint(20f, Color.WHITE, bold = true)
            canvas.drawText(ellipsize(bizName, bizTitlePaint, 310f), MARGIN_X, 44f, bizTitlePaint)

            val bizMetaParts = mutableListOf<String>()
            if (ownerName.isNotBlank() && !ownerName.equals(bizName, ignoreCase = true)) {
                bizMetaParts.add(ownerName)
            }
            if (bizMobile.isNotBlank()) bizMetaParts.add("Ph: $bizMobile")
            val bizMetaLine = bizMetaParts.joinToString("  •  ")
            if (bizMetaLine.isNotBlank()) {
                val p = makeTextPaint(10.5f, Color.parseColor("#E0F2FE"))
                canvas.drawText(ellipsize(bizMetaLine, p, 310f), MARGIN_X, 66f, p)
            }
            if (bizAddress.isNotBlank()) {
                val p = makeTextPaint(10f, Color.parseColor("#CCFBF1"))
                canvas.drawText(ellipsize(bizAddress, p, 310f), MARGIN_X, 84f, p)
            } else {
                val p = makeTextPaint(10f, Color.parseColor("#CCFBF1"))
                canvas.drawText("Work & Billing Account Statement", MARGIN_X, 84f, p)
            }

            // Right: Statement Title & Status Pill
            canvas.drawText(
                "BILL STATEMENT",
                CONTENT_RIGHT,
                40f,
                makeTextPaint(15f, Color.WHITE, bold = true, align = Paint.Align.RIGHT)
            )
            canvas.drawText(
                "Date: $statementDate",
                CONTENT_RIGHT,
                59f,
                makeTextPaint(10f, Color.parseColor("#E0F2FE"), align = Paint.Align.RIGHT)
            )

            val pillText = if (isAllPaid) "ALL DUES PAID" else "PAYMENT PENDING"
            val pillTextPaint = makeTextPaint(9.5f, if (isAllPaid) greenText else redText, bold = true, align = Paint.Align.CENTER)
            val pillWidth = pillTextPaint.measureText(pillText) + 22f
            val pillRect = RectF(CONTENT_RIGHT - pillWidth, 70f, CONTENT_RIGHT, 92f)
            fillPaint.color = if (isAllPaid) greenBg else redBg
            canvas.drawRoundRect(pillRect, 11f, 11f, fillPaint)
            canvas.drawText(pillText, pillRect.centerX(), pillRect.centerY() + 3.5f, pillTextPaint)

            var currentY = 132f

            // =========================================================================
            // CUSTOMER DETAILS BOX
            // =========================================================================
            val hasVillage = customer.village.isNotBlank()
            val hasNotes = customer.notes.isNotBlank()
            val custBoxHeight = 68f + (if (hasVillage) 16f else 0f) + (if (hasNotes) 16f else 0f)
            val custRect = RectF(MARGIN_X, currentY, CONTENT_RIGHT, currentY + custBoxHeight)

            fillPaint.color = lightBg
            canvas.drawRoundRect(custRect, 8f, 8f, fillPaint)
            strokePaint.color = borderColor
            canvas.drawRoundRect(custRect, 8f, 8f, strokePaint)

            canvas.drawText("CUSTOMER DETAILS", MARGIN_X + 14f, currentY + 20f, makeTextPaint(9.5f, headerBgColor, bold = true))
            canvas.drawText(
                ellipsize(customer.name, makeTextPaint(14f, darkText, bold = true), 315f),
                MARGIN_X + 14f,
                currentY + 40f,
                makeTextPaint(14f, darkText, bold = true)
            )
            var detailLineY = currentY + 57f
            if (customer.mobile.isNotBlank()) {
                canvas.drawText("Mobile: ${customer.mobile}", MARGIN_X + 14f, detailLineY, makeTextPaint(10.5f, bodyText))
                detailLineY += 16f
            }
            if (hasVillage) {
                val p = makeTextPaint(10.5f, bodyText)
                canvas.drawText(ellipsize("Village / Location: ${customer.village}", p, 330f), MARGIN_X + 14f, detailLineY, p)
                detailLineY += 16f
            }
            if (hasNotes) {
                val p = makeTextPaint(10f, mutedText)
                canvas.drawText(ellipsize("Notes: ${customer.notes}", p, 330f), MARGIN_X + 14f, detailLineY, p)
            }

            // Right side quick counts inside customer box
            canvas.drawText("ACCOUNT OVERVIEW", CONTENT_RIGHT - 14f, currentY + 20f, makeTextPaint(9.5f, mutedText, bold = true, align = Paint.Align.RIGHT))
            canvas.drawText("Total Jobs: ${sortedJobs.size}", CONTENT_RIGHT - 14f, currentY + 40f, makeTextPaint(10.5f, darkText, bold = true, align = Paint.Align.RIGHT))
            canvas.drawText("Payments Made: ${sortedPayments.size}", CONTENT_RIGHT - 14f, currentY + 56f, makeTextPaint(10.5f, bodyText, align = Paint.Align.RIGHT))
            val totalMinutes = sortedJobs.sumOf { it.billableDurationMinutes }
            canvas.drawText("Total Work Time: ${totalMinutes / 60}h ${totalMinutes % 60}m", CONTENT_RIGHT - 14f, currentY + 72f, makeTextPaint(10f, mutedText, align = Paint.Align.RIGHT))

            currentY += custBoxHeight + 14f

            // =========================================================================
            // 3 SUMMARY KPI CARDS (Total Billing | Total Paid | Pending Due)
            // =========================================================================
            val cardGap = 10f
            val kpiWidth = (CONTENT_WIDTH - cardGap * 2f) / 3f
            val kpiHeight = 58f

            fun drawKpiCard(x: Float, label: String, amountText: String, subText: String, bg: Int, border: Int, valueColor: Int) {
                val r = RectF(x, currentY, x + kpiWidth, currentY + kpiHeight)
                fillPaint.color = bg
                canvas.drawRoundRect(r, 8f, 8f, fillPaint)
                strokePaint.color = border
                canvas.drawRoundRect(r, 8f, 8f, strokePaint)

                canvas.drawText(label, x + 12f, currentY + 18f, makeTextPaint(9f, mutedText, bold = true))
                canvas.drawText(
                    ellipsize(amountText, makeTextPaint(16f, valueColor, bold = true), kpiWidth - 24f),
                    x + 12f,
                    currentY + 39f,
                    makeTextPaint(16f, valueColor, bold = true)
                )
                canvas.drawText(subText, x + 12f, currentY + 51f, makeTextPaint(8.5f, mutedText))
            }

            drawKpiCard(
                x = MARGIN_X,
                label = "TOTAL BILLING",
                amountText = "₹${formatIndianCurrency(totalBilling)}",
                subText = "${sortedJobs.size} service(s) billed",
                bg = blueBg,
                border = blueBorder,
                valueColor = blueText
            )
            drawKpiCard(
                x = MARGIN_X + kpiWidth + cardGap,
                label = "TOTAL PAID",
                amountText = "₹${formatIndianCurrency(effectivePaid)}",
                subText = "${sortedPayments.size} payment(s) received",
                bg = greenBg,
                border = greenBorder,
                valueColor = greenText
            )
            drawKpiCard(
                x = MARGIN_X + (kpiWidth + cardGap) * 2f,
                label = "PENDING DUE",
                amountText = if (pendingDue > 0) "₹${formatIndianCurrency(pendingDue)}" else "₹0",
                subText = if (pendingDue > 0) "Balance remaining" else "Fully paid — Thank you!",
                bg = if (pendingDue > 0) redBg else greenBg,
                border = if (pendingDue > 0) redBorder else greenBorder,
                valueColor = if (pendingDue > 0) redText else greenText
            )

            currentY += kpiHeight + 20f

            // =========================================================================
            // SECTION 1: SERVICE & WORK HISTORY TABLE
            // =========================================================================
            // Column layout (36f .. 559f = 523pt)
            val jColIdx = MARGIN_X + 6f       // 42
            val jColDate = MARGIN_X + 24f     // 60
            val jColService = MARGIN_X + 94f  // 130 (width ~140)
            val jColTime = MARGIN_X + 240f    // 276 (width ~86)
            val jColBillR = MARGIN_X + 388f   // 424 (right align)
            val jColPaidR = MARGIN_X + 452f   // 488 (right align)
            val jColDueR = CONTENT_RIGHT - 8f // 551 (right align)

            fun drawJobTableHeader(y: Float): Float {
                val rect = RectF(MARGIN_X, y, CONTENT_RIGHT, y + 24f)
                fillPaint.color = tableHeaderBg
                canvas.drawRoundRect(rect, 4f, 4f, fillPaint)
                val hp = makeTextPaint(9f, Color.WHITE, bold = true)
                val hpR = makeTextPaint(9f, Color.WHITE, bold = true, align = Paint.Align.RIGHT)

                val ty = y + 15.5f
                canvas.drawText("#", jColIdx, ty, hp)
                canvas.drawText("DATE", jColDate, ty, hp)
                canvas.drawText("SERVICE NAME", jColService, ty, hp)
                canvas.drawText("TIME & RATE", jColTime, ty, hp)
                canvas.drawText("BILL (₹)", jColBillR, ty, hpR)
                canvas.drawText("PAID (₹)", jColPaidR, ty, hpR)
                canvas.drawText("DUE (₹)", jColDueR, ty, hpR)
                return y + 26f
            }

            if (currentY + 60f > FOOTER_LIMIT_Y) {
                currentY = startContinuationPage()
            }

            canvas.drawText(
                "1. SERVICE & WORK DETAILS (${sortedJobs.size})",
                MARGIN_X,
                currentY,
                makeTextPaint(11.5f, headerBgColor, bold = true)
            )
            currentY += 8f
            currentY = drawJobTableHeader(currentY)

            if (sortedJobs.isEmpty()) {
                val emptyRect = RectF(MARGIN_X, currentY, CONTENT_RIGHT, currentY + 28f)
                fillPaint.color = lightBg
                canvas.drawRect(emptyRect, fillPaint)
                canvas.drawText("No work/service records found.", MARGIN_X + 12f, currentY + 18f, makeTextPaint(10f, mutedText))
                currentY += 32f
            } else {
                val servicePaint = makeTextPaint(9.5f, darkText, bold = true)
                val subPaint = makeTextPaint(8.5f, mutedText)
                val numPaint = makeTextPaint(9.5f, darkText, align = Paint.Align.RIGHT)
                val paidPaint = makeTextPaint(9.5f, greenText, bold = true, align = Paint.Align.RIGHT)
                val dueRedPaint = makeTextPaint(9.5f, redText, bold = true, align = Paint.Align.RIGHT)
                val duePaidPaint = makeTextPaint(9.5f, greenText, bold = true, align = Paint.Align.RIGHT)

                sortedJobs.forEachIndexed { index, job ->
                    val jobSpecificPayments = sortedPayments.filter { it.jobId == job.jobId }.sumOf { it.amount }
                    val actualJobPaid = when {
                        jobSpecificPayments > 0 -> jobSpecificPayments
                        sortedJobs.size == 1 -> effectivePaid
                        else -> job.paidAmount
                    }
                    val actualJobPending = maxOf(0.0, job.finalAmount - actualJobPaid)

                    val serviceLines = wrapLines(job.serviceName.ifBlank { "Service" }, servicePaint, 138f, maxLines = 2)
                    val rowHeight = if (serviceLines.size > 1) 36f else 30f

                    if (currentY + rowHeight > FOOTER_LIMIT_Y) {
                        currentY = startContinuationPage()
                        canvas.drawText(
                            "1. SERVICE & WORK DETAILS (Contd.)",
                            MARGIN_X,
                            currentY,
                            makeTextPaint(11f, headerBgColor, bold = true)
                        )
                        currentY += 8f
                        currentY = drawJobTableHeader(currentY)
                    }

                    if (index % 2 == 1) {
                        fillPaint.color = zebraBg
                        canvas.drawRect(MARGIN_X, currentY, CONTENT_RIGHT, currentY + rowHeight, fillPaint)
                    }

                    val baseLineY = currentY + 13.5f
                    canvas.drawText("${index + 1}", jColIdx, baseLineY, makeTextPaint(9.5f, mutedText))
                    canvas.drawText(job.date.ifBlank { "-" }, jColDate, baseLineY, makeTextPaint(9.5f, bodyText))

                    serviceLines.forEachIndexed { li, lineText ->
                        canvas.drawText(lineText, jColService, baseLineY + (li * 12f), servicePaint)
                    }

                    val hrs = job.billableDurationMinutes / 60
                    val mins = job.billableDurationMinutes % 60
                    canvas.drawText("${hrs}h ${mins}m", jColTime, baseLineY, makeTextPaint(9.5f, darkText))
                    canvas.drawText("@ ₹${formatIndianCurrency(job.rate)}/hr", jColTime, baseLineY + 11.5f, subPaint)

                    canvas.drawText("₹${formatIndianCurrency(job.finalAmount)}", jColBillR, baseLineY, numPaint)
                    canvas.drawText("₹${formatIndianCurrency(actualJobPaid)}", jColPaidR, baseLineY, paidPaint)
                    if (actualJobPending > 0.0) {
                        canvas.drawText("₹${formatIndianCurrency(actualJobPending)}", jColDueR, baseLineY, dueRedPaint)
                    } else {
                        canvas.drawText("Paid", jColDueR, baseLineY, duePaidPaint)
                    }

                    currentY += rowHeight
                    canvas.drawLine(MARGIN_X, currentY, CONTENT_RIGHT, currentY, linePaint)
                }

                // Total Row for Services
                if (currentY + 26f > FOOTER_LIMIT_Y) {
                    currentY = startContinuationPage()
                }
                val totalRect = RectF(MARGIN_X, currentY, CONTENT_RIGHT, currentY + 24f)
                fillPaint.color = totalRowBg
                canvas.drawRect(totalRect, fillPaint)
                val ty = currentY + 15.5f
                canvas.drawText("TOTAL", jColService, ty, makeTextPaint(9.5f, darkText, bold = true))
                canvas.drawText("₹${formatIndianCurrency(totalBilling)}", jColBillR, ty, makeTextPaint(9.5f, darkText, bold = true, align = Paint.Align.RIGHT))
                canvas.drawText("₹${formatIndianCurrency(effectivePaid)}", jColPaidR, ty, makeTextPaint(9.5f, greenText, bold = true, align = Paint.Align.RIGHT))
                canvas.drawText(
                    if (pendingDue > 0) "₹${formatIndianCurrency(pendingDue)}" else "₹0",
                    jColDueR,
                    ty,
                    makeTextPaint(9.5f, if (pendingDue > 0) redText else greenText, bold = true, align = Paint.Align.RIGHT)
                )
                currentY += 28f
            }

            currentY += 16f

            // =========================================================================
            // SECTION 2: PAYMENT HISTORY TABLE
            // =========================================================================
            val pColIdx = MARGIN_X + 6f       // 42
            val pColDate = MARGIN_X + 26f     // 62
            val pColDesc = MARGIN_X + 102f    // 138 (width ~235)
            val pColMethod = MARGIN_X + 350f  // 386 (width ~85)
            val pColAmtR = CONTENT_RIGHT - 8f // 551 (right align)

            fun drawPaymentTableHeader(y: Float): Float {
                val rect = RectF(MARGIN_X, y, CONTENT_RIGHT, y + 24f)
                fillPaint.color = headerBgColor
                canvas.drawRoundRect(rect, 4f, 4f, fillPaint)
                val hp = makeTextPaint(9f, Color.WHITE, bold = true)
                val hpR = makeTextPaint(9f, Color.WHITE, bold = true, align = Paint.Align.RIGHT)

                val ty = y + 15.5f
                canvas.drawText("#", pColIdx, ty, hp)
                canvas.drawText("DATE", pColDate, ty, hp)
                canvas.drawText("PAYMENT FOR (SERVICE / NOTES)", pColDesc, ty, hp)
                canvas.drawText("METHOD", pColMethod, ty, hp)
                canvas.drawText("PAID (₹)", pColAmtR, ty, hpR)
                return y + 26f
            }

            if (currentY + 64f > FOOTER_LIMIT_Y) {
                currentY = startContinuationPage()
            }

            canvas.drawText(
                "2. PAYMENT HISTORY (${sortedPayments.size})",
                MARGIN_X,
                currentY,
                makeTextPaint(11.5f, headerBgColor, bold = true)
            )
            currentY += 8f
            currentY = drawPaymentTableHeader(currentY)

            if (sortedPayments.isEmpty()) {
                val emptyRect = RectF(MARGIN_X, currentY, CONTENT_RIGHT, currentY + 28f)
                fillPaint.color = lightBg
                canvas.drawRect(emptyRect, fillPaint)
                canvas.drawText("No payments received yet.", MARGIN_X + 12f, currentY + 18f, makeTextPaint(10f, mutedText))
                currentY += 32f
            } else {
                val descPaint = makeTextPaint(9.5f, darkText, bold = true)
                val methodPaint = makeTextPaint(9.5f, bodyText)
                val amtPaint = makeTextPaint(10f, greenText, bold = true, align = Paint.Align.RIGHT)

                sortedPayments.forEachIndexed { index, payment ->
                    val linkedJob = when {
                        payment.jobId.isNotBlank() -> sortedJobs.find { it.jobId == payment.jobId }
                        sortedJobs.size == 1 -> sortedJobs.first()
                        else -> null
                    }
                    val paymentTitle = when {
                        linkedJob != null && linkedJob.serviceName.isNotBlank() &&
                            (payment.notes.isBlank() ||
                             payment.notes.equals("Payment", ignoreCase = true) ||
                             payment.notes.equals("Payment for Services", ignoreCase = true) ||
                             payment.notes.contains("job_")) -> "Payment for ${linkedJob.serviceName}"
                        payment.notes.isNotBlank() && !payment.notes.contains("job_") && !payment.notes.equals("Payment", ignoreCase = true) -> payment.notes
                        linkedJob != null && linkedJob.serviceName.isNotBlank() -> "Payment for ${linkedJob.serviceName}"
                        else -> "Payment via ${payment.method}"
                    }

                    val descLines = wrapLines(paymentTitle, descPaint, 236f, maxLines = 2)
                    val rowHeight = if (descLines.size > 1) 34f else 26f

                    if (currentY + rowHeight > FOOTER_LIMIT_Y) {
                        currentY = startContinuationPage()
                        canvas.drawText(
                            "2. PAYMENT HISTORY (Contd.)",
                            MARGIN_X,
                            currentY,
                            makeTextPaint(11f, headerBgColor, bold = true)
                        )
                        currentY += 8f
                        currentY = drawPaymentTableHeader(currentY)
                    }

                    if (index % 2 == 1) {
                        fillPaint.color = zebraBg
                        canvas.drawRect(MARGIN_X, currentY, CONTENT_RIGHT, currentY + rowHeight, fillPaint)
                    }

                    val baseLineY = currentY + 16f
                    canvas.drawText("${index + 1}", pColIdx, baseLineY, makeTextPaint(9.5f, mutedText))
                    canvas.drawText(payment.date.ifBlank { "-" }, pColDate, baseLineY, makeTextPaint(9.5f, bodyText))

                    descLines.forEachIndexed { li, lineText ->
                        canvas.drawText(lineText, pColDesc, baseLineY + (li * 12f), descPaint)
                    }

                    canvas.drawText(ellipsize(payment.method.ifBlank { "Cash" }, methodPaint, 84f), pColMethod, baseLineY, methodPaint)
                    canvas.drawText("₹${formatIndianCurrency(payment.amount)}", pColAmtR, baseLineY, amtPaint)

                    currentY += rowHeight
                    canvas.drawLine(MARGIN_X, currentY, CONTENT_RIGHT, currentY, linePaint)
                }

                // Total Row for Payments
                if (currentY + 26f > FOOTER_LIMIT_Y) {
                    currentY = startContinuationPage()
                }
                val totalPaySum = sortedPayments.sumOf { it.amount }
                val totalRect = RectF(MARGIN_X, currentY, CONTENT_RIGHT, currentY + 24f)
                fillPaint.color = greenBg
                canvas.drawRect(totalRect, fillPaint)
                val ty = currentY + 15.5f
                canvas.drawText("TOTAL PAYMENTS RECEIVED", pColDesc, ty, makeTextPaint(9.5f, greenText, bold = true))
                canvas.drawText("₹${formatIndianCurrency(totalPaySum)}", pColAmtR, ty, makeTextPaint(10f, greenText, bold = true, align = Paint.Align.RIGHT))
                currentY += 28f
            }

            currentY += 18f

            // =========================================================================
            // FINAL BALANCE SUMMARY CARD
            // =========================================================================
            val summaryBoxHeight = 84f
            if (currentY + summaryBoxHeight + 48f > FOOTER_LIMIT_Y) {
                currentY = startContinuationPage()
            }

            val summaryLeft = 265f
            val summaryRect = RectF(summaryLeft, currentY, CONTENT_RIGHT, currentY + summaryBoxHeight)
            fillPaint.color = lightBg
            canvas.drawRoundRect(summaryRect, 8f, 8f, fillPaint)
            strokePaint.color = if (isAllPaid) greenBorder else redBorder
            canvas.drawRoundRect(summaryRect, 8f, 8f, strokePaint)

            val labelX = summaryLeft + 14f
            val valRightX = CONTENT_RIGHT - 14f

            canvas.drawText("Total Work Billed:", labelX, currentY + 22f, makeTextPaint(10.5f, bodyText))
            canvas.drawText("₹${formatIndianCurrency(totalBilling)}", valRightX, currentY + 22f, makeTextPaint(10.5f, darkText, bold = true, align = Paint.Align.RIGHT))

            canvas.drawText("Total Amount Paid:", labelX, currentY + 42f, makeTextPaint(10.5f, bodyText))
            canvas.drawText("- ₹${formatIndianCurrency(effectivePaid)}", valRightX, currentY + 42f, makeTextPaint(10.5f, greenText, bold = true, align = Paint.Align.RIGHT))

            canvas.drawLine(labelX, currentY + 52f, valRightX, currentY + 52f, linePaint)

            canvas.drawText(
                if (isAllPaid) "Final Status:" else "Pending Balance Due:",
                labelX,
                currentY + 71f,
                makeTextPaint(11.5f, darkText, bold = true)
            )
            canvas.drawText(
                if (isAllPaid) "₹0 (All Paid)" else "₹${formatIndianCurrency(pendingDue)}",
                valRightX,
                currentY + 71f,
                makeTextPaint(12.5f, if (isAllPaid) greenText else redText, bold = true, align = Paint.Align.RIGHT)
            )

            // Draw final page footer with signature
            drawPageFooter(canvas, pageNumber, showSignature = true)
            pdfDocument.finishPage(page)

            // Save PDF file to cache
            val sanitizedName = customer.name.takeIf { it.isNotBlank() }
                ?.replace(Regex("[^A-Za-z0-9_]"), "_")
                ?.trim('_')
                ?.ifBlank { "Customer" } ?: "Customer"
            val file = File(context.cacheDir, "Statement_${sanitizedName}_${fileDate}.pdf")
            FileOutputStream(file).use { outputStream ->
                pdfDocument.writeTo(outputStream)
            }

            // Share PDF via FileProvider Intent
            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val shareSummary = buildString {
                append("Hello ${customer.name},\n")
                append("Here is your complete billing statement PDF from $bizName.\n")
                append("• Total Billing: ₹${formatIndianCurrency(totalBilling)}\n")
                append("• Total Paid: ₹${formatIndianCurrency(effectivePaid)}\n")
                if (pendingDue > 0) {
                    append("• Pending Due: ₹${formatIndianCurrency(pendingDue)}\n")
                } else {
                    append("• Status: All Paid\n")
                }
                append("Thank you!")
            }

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Bill Statement - ${customer.name}")
                putExtra(Intent.EXTRA_TEXT, shareSummary)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            context.startActivity(Intent.createChooser(shareIntent, "Share Customer Statement PDF"))
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Could not generate PDF: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        } finally {
            try {
                pdfDocument.close()
            } catch (_: Exception) {
            }
        }
    }
}
