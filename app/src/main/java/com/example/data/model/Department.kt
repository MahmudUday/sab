package com.example.data.model

import java.util.Locale

enum class Department(
    val displayName: String,
    val shortLabel: String,
    val description: String
) {
    ELECTROPLATERS(
        displayName = "Electroplaters",
        shortLabel = "Electroplaters",
        description = "Plating lines, bath operators, and finishing crew"
    ),
    MANAGEMENT(
        displayName = "Management",
        shortLabel = "Management",
        description = "Plant directors, managers, and floor leads"
    ),
    QC(
        displayName = "QC",
        shortLabel = "QC",
        description = "Quality control inspection and testing specialists"
    ),
    MAINTENANCE(
        displayName = "Maintenance",
        shortLabel = "Maintenance",
        description = "Mechanical, electrical, and tank maintenance team"
    ),
    SUPPORT_STAFF(
        displayName = "Support Staff",
        shortLabel = "Support Staff",
        description = "General operations, helpers, and facility support"
    ),
    RECEIVER_DELIVERY(
        displayName = "Receiver/Delivery",
        shortLabel = "Receiver/Delivery",
        description = "Incoming goods receiving, dispatch, and delivery"
    ),
    OTHER(
        displayName = "Other",
        shortLabel = "Other",
        description = "Cross-functional and unassigned personnel"
    );

    companion object {
        val canonicalNames: List<String> = entries.map { it.displayName }

        /**
         * Maps stored or synced department labels into one of the 7 canonical departments
         * without mutating historical database rows or breaking legacy "Electroplating" records.
         */
        fun fromStorageOrAlias(raw: String?): Department {
            val cleaned = normalizeToken(raw)
            if (cleaned.isEmpty()) return ELECTROPLATERS

            return when (cleaned) {
                "electroplaters",
                "electroplater",
                "electroplating",
                "plating" -> ELECTROPLATERS
                "management",
                "mgmt",
                "admin",
                "administration" -> MANAGEMENT
                "qc",
                "quality control",
                "quality assurance",
                "qa" -> QC
                "maintenance",
                "maint",
                "engineering" -> MAINTENANCE
                "support staff",
                "support",
                "helper",
                "staff" -> SUPPORT_STAFF
                "receiver/delivery",
                "receiver delivery",
                "receiver & delivery",
                "receiver and delivery",
                "receiver",
                "delivery",
                "receiving",
                "dispatch" -> RECEIVER_DELIVERY
                "other",
                "others",
                "general" -> OTHER
                else -> entries.firstOrNull {
                    normalizeToken(it.displayName) == cleaned || it.name.equals(cleaned, ignoreCase = true)
                } ?: OTHER
            }
        }

        fun normalizeForDisplay(raw: String?): String = fromStorageOrAlias(raw).displayName

        /**
         * Strict matcher for bulk Excel import validation so invalid/misspelled departments
         * can be highlighted for inline review instead of silently falling back to Other.
         */
        fun parseStrictForExcel(raw: String?): Department? {
            val cleaned = normalizeToken(raw)
            if (cleaned.isEmpty()) return null
            return when (cleaned) {
                "electroplaters",
                "electroplater",
                "electroplating" -> ELECTROPLATERS
                "management",
                "mgmt" -> MANAGEMENT
                "qc",
                "quality control" -> QC
                "maintenance",
                "maint" -> MAINTENANCE
                "support staff",
                "support" -> SUPPORT_STAFF
                "receiver/delivery",
                "receiver / delivery",
                "receiver delivery",
                "receiver & delivery",
                "receiver and delivery",
                "receiver",
                "delivery" -> RECEIVER_DELIVERY
                "other",
                "others" -> OTHER
                else -> entries.firstOrNull { normalizeToken(it.displayName) == cleaned }
            }
        }

        private fun normalizeToken(raw: String?): String {
            return raw.orEmpty()
                .trim()
                .replace(Regex("\\s+"), " ")
                .lowercase(Locale.ROOT)
        }
    }
}
