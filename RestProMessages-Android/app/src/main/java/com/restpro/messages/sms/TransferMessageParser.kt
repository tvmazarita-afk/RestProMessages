package com.restpro.messages.sms

data class ParsedTransfer(
    val provider: String,
    val amount: String,
    val senderName: String?,
    val senderPhone: String?,
    val walletNumber: String?,
    val balance: String?,
    val date: String?,
    val time: String?,
    val transactionId: String?,
    val originalBody: String
)

object TransferMessageParser {
    private val vodafoneStart = Regex(
        """تم\s+استلام\s+مبلغ\s+([\d,.]+)\s*جنيه\s+من\s+رقم\s+(\d{10,14})\s+المسجل\s+بإسم\s+(.+?)\s+على\s+رقم\s+محفظتك\s+(\d{10,14})""",
        RegexOption.IGNORE_CASE
    )
    private val balanceRegex = Regex("""رصيدك\s+الحالي\s*:\s*([\d,.]+)\s*جنيه""")
    private val dateRegex = Regex("""تاريخ\s+العملية\s*:\s*(\d{1,2}:\d{2})\s+(\d{1,2}-\d{1,2}-\d{2,4})""")
    private val operationRegex = Regex("""رقم\s+العملية\s*:\s*(\d+)""")

    fun parse(sender: String, body: String): ParsedTransfer? {
        val normalized = body.replace('\u00A0', ' ').trim()

        val vf = vodafoneStart.find(normalized)
        if (vf != null) {
            val date = dateRegex.find(normalized)
            return ParsedTransfer(
                provider = "VODAFONE_CASH",
                amount = vf.groupValues[1].replace(",", ""),
                senderPhone = vf.groupValues[2],
                senderName = vf.groupValues[3].trim(),
                walletNumber = vf.groupValues[4],
                balance = balanceRegex.find(normalized)?.groupValues?.get(1)?.replace(",", ""),
                date = date?.groupValues?.get(2),
                time = date?.groupValues?.get(1),
                transactionId = operationRegex.find(normalized)?.groupValues?.get(1),
                originalBody = normalized
            )
        }

        // InstaPay sample: "لقد استقبلت تحويل لحظي بمبلغ ...".
        // Accept only a clear incoming-transfer phrase and a transaction reference.
        val instaStart = Regex(
            """لقد\s+استقبلت\s+تحويل\s+لحظي\s+بمبلغ\s+([\d,.]+)\s*(?:جنيه|EGP)?""",
            RegexOption.IGNORE_CASE
        ).find(normalized) ?: return null

        val transactionId = Regex(
            """(?:رقم\s+المعاملة|رقم\s+المرجع|reference)\s*[:：]?\s*([A-Za-z0-9]{6,})""",
            RegexOption.IGNORE_CASE
        ).find(normalized)?.groupValues?.get(1)

        // Require a reference to avoid treating unrelated messages as confirmed transfers.
        if (transactionId.isNullOrBlank()) return null

        val senderName = Regex(
            """(?:من|المرسل)\s*[:：]?\s*(.+?)(?=\s+(?:بتاريخ|في\s+تاريخ|رقم\s+المعاملة|رقم\s+المرجع)|$)""",
            RegexOption.IGNORE_CASE
        ).find(normalized)?.groupValues?.get(1)?.trim()

        val dateTime = Regex(
            """(\d{1,2}/\d{1,2}/\d{2,4}).{0,20}?(\d{1,2}:\d{2})"""
        ).find(normalized)

        return ParsedTransfer(
            provider = "INSTAPAY",
            amount = instaStart.groupValues[1].replace(",", ""),
            senderName = senderName,
            senderPhone = null,
            walletNumber = null,
            balance = null,
            date = dateTime?.groupValues?.get(1),
            time = dateTime?.groupValues?.get(2),
            transactionId = transactionId,
            originalBody = normalized
        )
    }
}
