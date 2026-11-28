package com.comerciopos.app.printer

import android.graphics.Bitmap
import com.comerciopos.app.database.dao.SaleWithItems
import com.comerciopos.app.database.entity.CashShiftEntity
import com.comerciopos.app.domain.model.PaperWidth
import com.comerciopos.app.domain.model.StoreSettings
import java.io.ByteArrayOutputStream
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Constructor de comandos compatibles ESC/POS para impresoras térmicas de 58mm y 80mm.
 * Diseñado como clase pura para permitir pruebas unitarias determinísticas sin hardware físico.
 */
class EscPosCommandBuilder(
    private val paperWidth: PaperWidth = PaperWidth.MM_58,
    private val density: Int = 2,
    private val fontScale: Int = 1
) {
    private val out = ByteArrayOutputStream()
    private val cols: Int = paperWidth.columns

    fun initPrinter(): EscPosCommandBuilder = apply {
        out.write(byteArrayOf(0x1B, 0x40)) // ESC @ Initialize
        // Seleccionar densidad térmica compatible (ESC 7 n1 n2 n3 en modelos estándar)
        val heatTime = (60 + density.coerceIn(0, 4) * 20).coerceIn(60, 140)
        out.write(byteArrayOf(0x1B, 0x37, 0x07, heatTime.toByte(), 0x02))
        // Tamaño de letra base (0x00 normal, 0x11 doble cuando fontScale == 2 y 80mm)
        val sizeByte = if (fontScale >= 2 && paperWidth == PaperWidth.MM_80) 0x01 else 0x00
        out.write(byteArrayOf(0x1D, 0x21, sizeByte.toByte()))
    }

    fun alignLeft(): EscPosCommandBuilder = apply {
        out.write(byteArrayOf(0x1B, 0x61, 0x00))
    }

    fun alignCenter(): EscPosCommandBuilder = apply {
        out.write(byteArrayOf(0x1B, 0x61, 0x01))
    }

    fun alignRight(): EscPosCommandBuilder = apply {
        out.write(byteArrayOf(0x1B, 0x61, 0x02))
    }

    fun bold(enabled: Boolean): EscPosCommandBuilder = apply {
        out.write(byteArrayOf(0x1B, 0x45, if (enabled) 0x01 else 0x00))
    }

    fun textLine(text: String = ""): EscPosCommandBuilder = apply {
        val clean = sanitizeAscii(text)
        out.write(clean.toByteArray(Charsets.US_ASCII))
        out.write(0x0A)
    }

    fun separator(char: Char = '-'): EscPosCommandBuilder = apply {
        textLine(char.toString().repeat(cols))
    }

    fun keyValueLine(left: String, right: String): EscPosCommandBuilder = apply {
        val cleanLeft = sanitizeAscii(left)
        val cleanRight = sanitizeAscii(right)
        val maxLeft = (cols - cleanRight.length - 1).coerceAtLeast(1)
        val truncatedLeft = if (cleanLeft.length > maxLeft) cleanLeft.take(maxLeft) else cleanLeft
        val spaces = (cols - truncatedLeft.length - cleanRight.length).coerceAtLeast(1)
        textLine(truncatedLeft + " ".repeat(spaces) + cleanRight)
    }

    fun wrappedText(text: String): EscPosCommandBuilder = apply {
        val words = sanitizeAscii(text).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return@apply
        val line = StringBuilder()
        for (word in words) {
            if (line.isEmpty()) {
                line.append(word.take(cols))
            } else if (line.length + 1 + word.length <= cols) {
                line.append(' ').append(word)
            } else {
                textLine(line.toString())
                line.clear()
                line.append(word.take(cols))
            }
        }
        if (line.isNotEmpty()) textLine(line.toString())
    }

    /**
     * Imprime un bitmap monocromático usando el comando raster GS v 0.
     */
    fun printBitmap(bitmap: Bitmap): EscPosCommandBuilder = apply {
        val maxWidth = if (paperWidth == PaperWidth.MM_58) 384 else 576
        val targetWidth = minOf(bitmap.width, maxWidth)
        val scale = targetWidth.toFloat() / bitmap.width.toFloat()
        val targetHeight = (bitmap.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)

        val widthBytes = (targetWidth + 7) / 8
        val xL = (widthBytes % 256).toByte()
        val xH = (widthBytes / 256).toByte()
        val yL = (targetHeight % 256).toByte()
        val yH = (targetHeight / 256).toByte()

        alignCenter()
        out.write(byteArrayOf(0x1D, 0x76, 0x30, 0x00, xL, xH, yL, yH))

        for (y in 0 until targetHeight) {
            for (byteIdx in 0 until widthBytes) {
                var slice = 0
                for (bit in 0 until 8) {
                    val x = byteIdx * 8 + bit
                    if (x < targetWidth) {
                        val pixel = scaled.getPixel(x, y)
                        val alpha = (pixel ushr 24) and 0xFF
                        val r = (pixel ushr 16) and 0xFF
                        val g = (pixel ushr 8) and 0xFF
                        val b = pixel and 0xFF
                        val luminance = (0.299 * r + 0.587 * g + 0.114 * b)
                        if (alpha > 128 && luminance < 150) {
                            slice = slice or (1 shl (7 - bit))
                        }
                    }
                }
                out.write(slice)
            }
        }
        out.write(0x0A)
        alignLeft()
    }

    fun feed(lines: Int = 3): EscPosCommandBuilder = apply {
        repeat(lines.coerceIn(1, 8)) { out.write(0x0A) }
    }

    fun cutPaper(): EscPosCommandBuilder = apply {
        feed(3)
        out.write(byteArrayOf(0x1D, 0x56, 0x42, 0x00)) // GS V B 0 Partial cut
    }

    fun build(): ByteArray = out.toByteArray()

    private fun sanitizeAscii(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        return normalized.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace(Regex("[^\\x20-\\x7E]"), " ")
    }

    companion object {
        fun buildSaleTicket(
            saleWithItems: SaleWithItems,
            settings: StoreSettings,
            logoBitmap: Bitmap? = null,
            isReprint: Boolean = false
        ): ByteArray {
            val sale = saleWithItems.sale
            val fmt = SimpleDateFormat(settings.dateFormatPattern, Locale.getDefault())
            val sym = settings.currencySymbol
            val builder = EscPosCommandBuilder(
                paperWidth = settings.paperWidth,
                density = settings.printerDensity,
                fontScale = settings.printerFontScale
            ).initPrinter()

            if (logoBitmap != null) {
                builder.printBitmap(logoBitmap)
            }

            builder.alignCenter()
                .bold(true)
                .wrappedText(settings.businessName)
                .bold(false)
            if (settings.address.isNotBlank()) builder.wrappedText(settings.address)
            if (settings.phone.isNotBlank()) builder.textLine("Tel: ${settings.phone}")
            if (settings.ticketHeader.isNotBlank()) builder.wrappedText(settings.ticketHeader)
            if (isReprint) {
                builder.bold(true).textLine("*** REIMPRESION ***").bold(false)
            }

            builder.alignLeft()
                .separator('=')
                .keyValueLine("Sucursal:", sale.branchName)
                .keyValueLine("Caja:", sale.posTerminalName)
                .keyValueLine("Ticket:", sale.ticketNumber)
                .keyValueLine("Fecha:", fmt.format(Date(sale.createdAtEpochMillis)))
                .keyValueLine("Cajero:", sale.cashierName)
            if (!sale.customerName.isNullOrBlank()) {
                builder.keyValueLine("Cliente:", sale.customerName)
            }
            builder.separator('-')
                .bold(true)
                .keyValueLine("CANT x DESCRIPCION", "IMPORTE")
                .bold(false)

            for (item in saleWithItems.items) {
                val qtyStr = if (item.quantity % 1.0 == 0.0) {
                    item.quantity.toInt().toString()
                } else {
                    "%.2f".format(Locale.US, item.quantity)
                }
                builder.wrappedText(item.productName)
                val unitFormatted = "$qtyStr x $sym${formatMoney(item.unitPriceCents)}"
                val lineFormatted = "$sym${formatMoney(item.lineTotalCents)}"
                builder.keyValueLine("  $unitFormatted", lineFormatted)
                if (item.discountCents > 0L) {
                    builder.keyValueLine("  Desc. linea:", "-$sym${formatMoney(item.discountCents)}")
                }
            }

            builder.separator('-')
                .keyValueLine("Subtotal:", "$sym${formatMoney(sale.subtotalCents)}")
            if (sale.discountCents > 0L) {
                builder.keyValueLine("Descuentos:", "-$sym${formatMoney(sale.discountCents)}")
            }
            if (sale.taxCents > 0L) {
                builder.keyValueLine("Impuestos:", "$sym${formatMoney(sale.taxCents)}")
            }
            builder.bold(true)
                .keyValueLine("TOTAL (${settings.currencyCode}):", "$sym${formatMoney(sale.totalCents)}")
                .bold(false)
                .separator('-')
                .keyValueLine("Pago (${sale.paymentMethod.label}):", "$sym${formatMoney(sale.amountReceivedCents)}")
                .keyValueLine("Cambio:", "$sym${formatMoney(sale.changeCents)}")
                .separator('=')
                .alignCenter()

            if (settings.ticketFooter.isNotBlank()) {
                builder.wrappedText(settings.ticketFooter)
            }
            return builder.cutPaper().build()
        }

        fun buildTestTicket(settings: StoreSettings): ByteArray {
            val fmt = SimpleDateFormat(settings.dateFormatPattern, Locale.getDefault())
            return EscPosCommandBuilder(
                paperWidth = settings.paperWidth,
                density = settings.printerDensity,
                fontScale = settings.printerFontScale
            ).initPrinter()
                .alignCenter()
                .bold(true)
                .wrappedText(settings.businessName)
                .bold(false)
                .textLine("TICKET DE PRUEBA ESC/POS")
                .separator('=')
                .alignLeft()
                .keyValueLine("Papel:", settings.paperWidth.label)
                .keyValueLine("Densidad:", settings.printerDensity.toString())
                .keyValueLine("Impresora:", settings.printerName ?: "Conectada")
                .keyValueLine("Fecha:", fmt.format(Date()))
                .separator('-')
                .alignCenter()
                .wrappedText("Impresion Bluetooth verificada correctamente.")
                .cutPaper()
                .build()
        }

        fun buildCashCutTicket(
            shift: CashShiftEntity,
            settings: StoreSettings,
            branchName: String? = null,
            terminalName: String? = null
        ): ByteArray {
            val fmt = SimpleDateFormat(settings.dateFormatPattern, Locale.getDefault())
            val sym = settings.currencySymbol
            return EscPosCommandBuilder(
                paperWidth = settings.paperWidth,
                density = settings.printerDensity,
                fontScale = settings.printerFontScale
            ).initPrinter()
                .alignCenter()
                .bold(true)
                .wrappedText(settings.businessName)
                .textLine("CORTE DE CAJA #${shift.id}")
                .bold(false)
                .alignLeft()
                .separator('=')
                .keyValueLine("Sucursal:", branchName ?: "Sucursal #${shift.branchId}")
                .keyValueLine("Caja:", terminalName ?: "Caja #${shift.posTerminalId}")
                .keyValueLine("Apertura:", fmt.format(Date(shift.openedAtEpochMillis)))
                .keyValueLine("Abrio:", shift.openingUsername)
                .keyValueLine("Cierre:", shift.closedAtEpochMillis?.let { fmt.format(Date(it)) } ?: "-")
                .keyValueLine("Cerro:", shift.closingUsername ?: "-")
                .separator('-')
                .keyValueLine("Fondo inicial:", "$sym${formatMoney(shift.initialFundCents)}")
                .keyValueLine("Ventas Efectivo:", "$sym${formatMoney(shift.totalCashSalesCents)}")
                .keyValueLine("Ventas Tarjeta:", "$sym${formatMoney(shift.totalCardSalesCents)}")
                .keyValueLine("Transferencias:", "$sym${formatMoney(shift.totalTransferSalesCents)}")
                .keyValueLine("Otros pagos:", "$sym${formatMoney(shift.totalOtherSalesCents)}")
                .keyValueLine("Ingresos caja:", "$sym${formatMoney(shift.totalInflowsCents)}")
                .keyValueLine("Retiros caja:", "-$sym${formatMoney(shift.totalWithdrawalsCents)}")
                .keyValueLine("Devoluciones:", "-$sym${formatMoney(shift.totalReturnsCents)}")
                .separator('-')
                .bold(true)
                .keyValueLine("Efectivo esperado:", "$sym${formatMoney(shift.expectedCashCents)}")
                .keyValueLine("Efectivo contado:", "$sym${formatMoney(shift.countedCashCents ?: 0L)}")
                .keyValueLine("Diferencia:", "$sym${formatMoney(shift.differenceCents ?: 0L)}")
                .bold(false)
                .separator('=')
                .cutPaper()
                .build()
        }

        private fun formatMoney(cents: Long): String = "%.2f".format(Locale.US, cents / 100.0)
    }
}
