package com.formswift

object Fields {
    val synonyms: Map<String, List<String>> = linkedMapOf(
        "Full Name" to listOf("full name", "name", "applicant name", "candidate name", "student name", "name of applicant", "name of candidate", "आवेदक का नाम", "नाम", "पूरा नाम"),
        "Father's Name" to listOf("father name", "fathers name", "name of father", "पिता का नाम"),
        "Mother's Name" to listOf("mother name", "mothers name", "name of mother", "माता का नाम"),
        "Date of Birth" to listOf("date of birth", "dob", "birth date", "janm tithi", "जन्म तिथि"),
        "Gender" to listOf("gender", "sex", "लिंग"),
        "Address" to listOf("address", "permanent address", "पता"),
        "State" to listOf("state", "राज्य"),
        "District" to listOf("district", "जिला"),
        "PIN Code" to listOf("pin code", "pincode", "postal code", "पिन कोड"),
        "Aadhaar Number" to listOf("aadhaar", "aadhar", "आधार"),
        "PAN Number" to listOf("pan number", "pan no", "pan card", "permanent account number"),
        "Roll Number" to listOf("roll number", "roll no", "अनुक्रमांक"),
        "Registration Number" to listOf("registration number", "registration no", "enrolment number"),
        "Board Name" to listOf("board name", "name of board", "board"),
        "Percentage" to listOf("percentage", "प्रतिशत"),
        "Certificate Number" to listOf("certificate number", "certificate no"),
        "Category" to listOf("category", "caste category", "वर्ग", "श्रेणी"),
        "Passport Number" to listOf("passport number", "passport no"),
        "Voter ID" to listOf("voter id", "epic no"),
        "Driving License" to listOf("driving licence", "driving license", "dl no"),
        "Mobile" to listOf("mobile", "phone number", "contact number", "मोबाइल"),
        "Email" to listOf("email", "email address", "email id", "ईमेल")
    )

    fun normalize(s: String) = s.lowercase().replace(Regex("['’]s\\b"), "")
        .replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), " ")
        .replace(Regex("\\b(your|enter|the|required)\\b"), "")
        .trim().replace(Regex(" +"), " ")

    /** Returns key and confidence (0-100), or null if unsure. */
    fun match(label: String, keys: Collection<String>): Pair<String, Int>? {
        val l = normalize(label)
        if (l.isEmpty()) return null
        keys.firstOrNull { normalize(it) == l }?.let { return it to 100 }
        val hits = synonyms.flatMap { (k, v) -> v.map { k to normalize(it) } }
        hits.firstOrNull { it.second == l }?.let { return it.first to 100 }
        // Bare "name" must match exactly, so "School name" is never filled with a person's name.
        val best = hits.filter { it.second !in listOf("name", "नाम") && " $l ".contains(" ${it.second} ") }
            .maxByOrNull { it.second.length } ?: return null
        val relative = Regex("father|mother|guardian|spouse|husband|पिता|माता")
        if (relative.containsMatchIn(l) && !best.first.contains("'s")) return null
        return best.first to 80
    }

    data class Value(val text: String, val confidence: Int)

    fun parse(text: String): Map<String, Value> {
        val out = linkedMapOf<String, Value>()
        fun put(k: String, v: String, c: Int) { if (v.isNotBlank()) out.putIfAbsent(k, Value(v.trim(), c)) }
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        lines.forEachIndexed { i, line ->
            val parts = line.split(Regex("\\s*[:：]\\s*"), limit = 2)
            val key = match(parts[0].substringAfter("/"), synonyms.keys)?.first ?: return@forEachIndexed
            val value = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: lines.getOrNull(i + 1) ?: return@forEachIndexed
            put(key, value, if (parts.size == 2) 85 else 60)
        }
        fun find(k: String, pattern: String, c: Int = 90) { Regex(pattern).find(text)?.let { put(k, it.value, c) } }
        find("Aadhaar Number", "\\b[2-9]\\d{3} ?\\d{4} ?\\d{4}\\b")
        find("PAN Number", "\\b[A-Z]{5}\\d{4}[A-Z]\\b", 95)
        find("Date of Birth", "\\b\\d{2}[/-]\\d{2}[/-]\\d{4}\\b", 65)
        find("PIN Code", "(?<!\\d[ ]?)\\b[1-9]\\d{5}\\b", 65)
        find("Gender", "(?i)\\b(female|male|transgender)\\b")
        // Aadhaar prints the holder's name just above the DOB line, with no label.
        val dob = lines.indexOfFirst { it.contains("DOB", true) || it.contains("जन्म") }
        if (dob > 0 && "Aadhaar Number" in out) put("Full Name", lines[dob - 1], 50)
        return out
    }
}
