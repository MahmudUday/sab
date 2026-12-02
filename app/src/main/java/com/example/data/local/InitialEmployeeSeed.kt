package com.example.data.local

import com.example.data.model.EmployeeEntity
import com.example.data.model.EmploymentStatus

object InitialEmployeeSeed {
    private val rawRecords: List<Triple<String, String, String>> = listOf(
        Triple("237", "Anower Hossain", "Tech Leader"),
        Triple("381", "Md.Jahid Hossen", "Sr.Leader"),
        Triple("468", "Md. Parvez", "Junior Operator"),
        Triple("916", "Md Khokhon Mia", "Junior Operator"),
        Triple("1418", "Md Khorshed Alam", "Tec Technician"),
        Triple("1669", "Gohin Chakma", "Operator"),
        Triple("1701", "Rana Hamid", "Junior Operator"),
        Triple("2685", "Rikhen Chakma", "Junior Operator"),
        Triple("3003", "Md. Shanto Islam", "Sr. Operator"),
        Triple("3006", "Md.Rasel Mia", "Sr. Operator"),
        Triple("3098", "Md.Raihan", "Operator"),
        Triple("3105", "Zahirul Islam", "Operator"),
        Triple("3293", "Md.Mahin Uddin", "Operator"),
        Triple("3345", "Nilron Chakma", "Junior Operator"),
        Triple("3358", "Md. Delour Hossian", "Tec Technician"),
        Triple("3495", "Md.Maruf Khan", "Junior Operator"),
        Triple("3827", "Prantu Chakma", "Helper"),
        Triple("3840", "Md. Rashedul Karim", "Operator"),
        Triple("3922", "Md. Mehedi Hasan", "Helper"),
        Triple("4034", "Salman Parsi", "Helper"),
        Triple("4212", "Md. Sujan Mia", "Sr. Operator"),
        Triple("4215", "Abdul Karim", "Helper"),
        Triple("4228", "Lisan Tripura", "Helper"),
        Triple("4290", "Md. Shah Jahan", "Sr. Operator"),
        Triple("4372", "Usapru Marma", "Junior Operator"),
        Triple("4398", "Hamanta Tripura", "Helper"),
        Triple("4407", "Joshim Uddin", "Helper"),
        Triple("4425", "Md.Moznu Mia", "Helper"),
        Triple("4467", "Abuhoria", "Tec Technician"),
        Triple("4474", "Md. Hazrut Ali", "Helper"),
        Triple("4479", "Md. Lukman Mia", "Operator"),
        Triple("4550", "Sujib Chakma", "Helper"),
        Triple("4570", "Abdul Jalil", "Tec Technician"),
        Triple("4586", "Md. Jahidul Islam", "Tec Technician"),
        Triple("4664", "Md. Rahidul Islam", "Helper"),
        Triple("4665", "Md. Anisur Rahman", "Helper"),
        Triple("4739", "Md. Aminar Islam", "Operator"),
        Triple("4803", "Md. Toufiq Ahmmed Pranto", "Helper"),
        Triple("4836", "Md. Sweet Rahman", "Sr. Operator"),
        Triple("4846", "MD. Jahid Hasan Tanim", "Operator"),
        Triple("4863", "Md. Suzan Hossain", "Operator"),
        Triple("4874", "Md. Tanvir Ahamed", "Operator"),
        Triple("4913", "Mohammad", "Helper"),
        Triple("4929", "Md. Selim Reza", "Helper"),
        Triple("4932", "Md. Faruk Hossen", "Helper"),
        Triple("4973", "Razaul Karim", "Operator"),
        Triple("4979", "Md. Mehedi Hasan", "Sr. Operator"),
        Triple("5042", "Md. Kawser", "Operator"),
        Triple("5043", "MD. Sojib Hossain", "Tec Technician"),
        Triple("5044", "Md. Hosan Ali", "Operator"),
        Triple("5045", "Sourov Chandra Goswami", "Operator"),
        Triple("5052", "Md Toufik Khandoker", "Helper"),
        Triple("5139", "CHIKKOLO CHAKMA", "Junior Operator"),
        Triple("5162", "SREE DIPON CHANDRA RAY", "Operator")
    )

    fun createInitialEntities(baseTimestamp: Long = System.currentTimeMillis()): List<EmployeeEntity> {
        return rawRecords.mapIndexed { index, (id, name, designation) ->
            val ts = baseTimestamp + index
            EmployeeEntity(
                employeeId = id,
                fullName = name,
                designation = designation,
                department = "Electroplating",
                photoPath = null,
                joiningDate = "",
                contactNumber = "",
                remarks = "",
                status = EmploymentStatus.ACTIVE,
                leavingDate = null,
                departureRemarks = null,
                needsVerification = false,
                createdAt = ts,
                updatedAt = ts
            )
        }
    }
}
