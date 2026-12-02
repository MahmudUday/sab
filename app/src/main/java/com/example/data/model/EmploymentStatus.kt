package com.example.data.model

enum class EmploymentStatus(val label: String) {
    ACTIVE("Active"),
    RESIGNED("Resigned"),
    TERMINATED("Terminated");

    companion object {
        fun fromString(value: String?): EmploymentStatus {
            return entries.firstOrNull {
                it.name.equals(value?.trim(), ignoreCase = true) ||
                    it.label.equals(value?.trim(), ignoreCase = true)
            } ?: ACTIVE
        }
    }
}
