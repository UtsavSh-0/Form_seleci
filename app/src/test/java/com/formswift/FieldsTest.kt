package com.formswift

import org.junit.Assert.*
import org.junit.Test

class FieldsTest {
    private fun key(s: String) = Fields.match(s, Fields.synonyms.keys)?.first
    @Test fun labels() {
        assertEquals("Full Name", key("Candidate's Name *"))
        assertEquals("Father's Name", key("पिता का नाम"))
        assertNull(key("School name"))
    }
    @Test fun pan() = assertEquals("ABCDE1234F", Fields.parse("ABCDE1234F")["PAN Number"]?.text)
}
