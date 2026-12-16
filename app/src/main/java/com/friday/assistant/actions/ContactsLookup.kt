package com.friday.assistant.actions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class ContactMatch(
    val displayName: String,
    val phoneNumber: String
)

sealed interface ContactLookupResult {
    data object MissingPermission : ContactLookupResult
    data object NotFound : ContactLookupResult
    data class Found(val match: ContactMatch, val alternateNames: List<String> = emptyList()) : ContactLookupResult
}

/**
 * Queries Android Contacts safely for voice calling and messaging.
 */
object ContactsLookup {

    fun hasReadContactsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun findByNameOrNumber(context: Context, rawQuery: String): ContactLookupResult {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return ContactLookupResult.NotFound

        // Allow direct spoken phone numbers without needing READ_CONTACTS
        val digitsOnly = trimmed.filter { it.isDigit() || it == '+' }
        if (digitsOnly.count { it.isDigit() } >= 7) {
            return ContactLookupResult.Found(ContactMatch(displayName = trimmed, phoneNumber = digitsOnly))
        }

        if (!hasReadContactsPermission(context)) {
            return ContactLookupResult.MissingPermission
        }

        val queryLower = trimmed.lowercase()
        val matches = mutableListOf<Pair<ContactMatch, Int>>()

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )

        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val nameCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (nameCol < 0 || numCol < 0) return ContactLookupResult.NotFound

                val seen = HashSet<String>()
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol)?.trim().orEmpty()
                    val number = cursor.getString(numCol)?.trim().orEmpty()
                    if (name.isEmpty() || number.isEmpty()) continue

                    val dedupKey = "${name.lowercase()}|${number.filter { it.isDigit() }}"
                    if (!seen.add(dedupKey)) continue

                    val lower = name.lowercase()
                    val score = when {
                        lower == queryLower -> 100
                        lower.startsWith(queryLower) -> 80
                        lower.split(" ").any { it == queryLower } -> 70
                        lower.contains(queryLower) -> 50
                        else -> 0
                    }
                    if (score > 0) {
                        matches.add(ContactMatch(name, number) to score)
                    }
                }
            }
        } catch (_: SecurityException) {
            return ContactLookupResult.MissingPermission
        }

        if (matches.isEmpty()) return ContactLookupResult.NotFound

        val sorted = matches.sortedByDescending { it.second }
        val top = sorted.first().first
        val alternates = sorted.drop(1).map { it.first.displayName }.distinct().take(3)
        return ContactLookupResult.Found(top, alternates)
    }
}
