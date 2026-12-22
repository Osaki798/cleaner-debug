package ru.cleaner.app.data

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MIN_PHONE_DIGITS = 7
private const val PHONE_KEY_DIGITS = 10
private const val VCARD_MIME_TYPE = "text/vcard"
private const val BACKUP_FOLDER = "Чистильщик"
private const val BACKUP_STAMP_PATTERN = "yyyyMMdd-HHmmss"
private val NAME_TYPE = CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
private val PHONE_TYPE = CommonDataKinds.Phone.CONTENT_ITEM_TYPE
private val EMAIL_TYPE = CommonDataKinds.Email.CONTENT_ITEM_TYPE
private val ORGANIZATION_TYPE = CommonDataKinds.Organization.CONTENT_ITEM_TYPE

data class RawContact(
    val id: Long,
    val name: String,
    val phones: List<String>,
    val emails: List<String>,
    val organization: String,
) {
    val filledFields: Int
        get() = phones.size + emails.size + listOf(name, organization).count { it.isNotBlank() }
}

data class DuplicateGroup(val contacts: List<RawContact>) {
    val keeper: RawContact = contacts.maxBy { it.filledFields }
    val extras: List<RawContact> = contacts.filter { it.id != keeper.id }
}

data class ContactsScan(val totalContacts: Int, val groups: List<DuplicateGroup>)

data class MergeResult(val removedContacts: Int, val mergedFields: Int, val backupName: String?)

class ContactsCleaner(private val context: Context) {

    private val resolver = context.contentResolver

    fun scan(): ContactsScan {
        val contacts = loadRawContacts()
        return ContactsScan(totalContacts = contacts.size, groups = findDuplicateGroups(contacts))
    }

    fun merge(groups: List<DuplicateGroup>): MergeResult {
        val extras = groups.flatMap { it.extras }
        if (extras.isEmpty()) return MergeResult(removedContacts = 0, mergedFields = 0, backupName = null)

        val backupName = saveBackupToDownloads(extras)
        val operations = ArrayList<ContentProviderOperation>()
        var mergedFields = 0

        groups.forEach { group ->
            val keeper = group.keeper
            val knownPhones = keeper.phones.mapTo(mutableSetOf(), ::phoneIdentity)
            group.extras.flatMap { it.phones }.forEach { phone ->
                if (knownPhones.add(phoneIdentity(phone))) {
                    operations += dataInsert(keeper.id, PHONE_TYPE, phone)
                    mergedFields++
                }
            }
            val knownEmails = keeper.emails.toMutableSet()
            group.extras.flatMap { it.emails }.forEach { email ->
                if (knownEmails.add(email)) {
                    operations += dataInsert(keeper.id, EMAIL_TYPE, email)
                    mergedFields++
                }
            }
        }

        extras.forEach { contact ->
            operations += ContentProviderOperation
                .newDelete(ContentUris.withAppendedId(RawContacts.CONTENT_URI, contact.id))
                .build()
        }
        resolver.applyBatch(ContactsContract.AUTHORITY, operations)
        return MergeResult(removedContacts = extras.size, mergedFields = mergedFields, backupName = backupName)
    }

    private fun loadRawContacts(): List<RawContact> {
        val drafts = LinkedHashMap<Long, ContactDraft>()
        val selection = "${Data.MIMETYPE} IN (?, ?, ?, ?)"
        val mimeTypes = arrayOf(NAME_TYPE, PHONE_TYPE, EMAIL_TYPE, ORGANIZATION_TYPE)

        resolver.query(
            Data.CONTENT_URI,
            arrayOf(Data.RAW_CONTACT_ID, Data.MIMETYPE, Data.DATA1),
            selection,
            mimeTypes,
            null,
        )?.use { cursor ->
            val rawIdColumn = cursor.getColumnIndexOrThrow(Data.RAW_CONTACT_ID)
            val mimeColumn = cursor.getColumnIndexOrThrow(Data.MIMETYPE)
            val valueColumn = cursor.getColumnIndexOrThrow(Data.DATA1)
            while (cursor.moveToNext()) {
                val value = cursor.getString(valueColumn)?.trim().orEmpty()
                if (value.isEmpty()) continue
                val draft = drafts.getOrPut(cursor.getLong(rawIdColumn)) { ContactDraft() }
                when (cursor.getString(mimeColumn)) {
                    NAME_TYPE -> draft.name = value
                    PHONE_TYPE -> draft.phones += value
                    EMAIL_TYPE -> draft.emails += value.lowercase()
                    ORGANIZATION_TYPE -> draft.organization = value
                }
            }
        }
        return drafts.map { (id, draft) -> draft.toRawContact(id) }
    }

    private fun findDuplicateGroups(contacts: List<RawContact>): List<DuplicateGroup> {
        val parent = IntArray(contacts.size) { it }

        fun root(index: Int): Int {
            var current = index
            while (parent[current] != current) {
                parent[current] = parent[parent[current]]
                current = parent[current]
            }
            return current
        }

        val firstOwner = HashMap<String, Int>()
        contacts.forEachIndexed { index, contact ->
            contact.identityKeys().forEach { key ->
                val other = firstOwner.putIfAbsent(key, index)
                if (other != null) parent[root(other)] = root(index)
            }
        }

        return contacts.indices
            .groupBy { root(it) }
            .values
            .filter { it.size > 1 }
            .map { indices -> DuplicateGroup(indices.map { contacts[it] }) }
            .sortedByDescending { it.contacts.size }
    }

    private fun dataInsert(rawContactId: Long, mimeType: String, value: String): ContentProviderOperation =
        ContentProviderOperation.newInsert(Data.CONTENT_URI)
            .withValue(Data.RAW_CONTACT_ID, rawContactId)
            .withValue(Data.MIMETYPE, mimeType)
            .withValue(Data.DATA1, value)
            .build()

    private fun saveBackupToDownloads(contacts: List<RawContact>): String {
        val fileName = "removed-contacts-${SimpleDateFormat(BACKUP_STAMP_PATTERN, Locale.US).format(Date())}.vcf"
        val text = contacts.joinToString(separator = "") { it.toVCard() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            writeWithMediaStore(fileName, text)
        } else {
            writeToLegacyDownloads(fileName, text)
        }
        return fileName
    }

    private fun writeWithMediaStore(fileName: String, text: String) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, VCARD_MIME_TYPE)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$BACKUP_FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Не удалось создать файл в «Загрузках»")
        val output = resolver.openOutputStream(uri)
            ?: throw IOException("Нет доступа к файлу копии")
        output.bufferedWriter().use { it.write(text) }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    }

    private fun writeToLegacyDownloads(fileName: String, text: String) {
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val folder = File(downloads, BACKUP_FOLDER)
        if (!folder.exists() && !folder.mkdirs()) throw IOException("Не удалось создать папку в «Загрузках»")
        File(folder, fileName).writeText(text)
    }
}

private class ContactDraft {
    var name = ""
    var organization = ""
    val phones = mutableListOf<String>()
    val emails = mutableListOf<String>()

    fun toRawContact(id: Long) = RawContact(
        id = id,
        name = name,
        phones = phones.toList(),
        emails = emails.toList(),
        organization = organization,
    )
}

private fun RawContact.identityKeys(): List<String> =
    phones.map(::phoneKey).filter { it.isNotEmpty() }.map { "phone:$it" } +
        emails.map { "email:$it" }

private fun phoneKey(phone: String): String {
    val digits = phone.filter(Char::isDigit)
    return if (digits.length < MIN_PHONE_DIGITS) "" else digits.takeLast(PHONE_KEY_DIGITS)
}

private fun phoneIdentity(phone: String): String = phoneKey(phone).ifEmpty { phone }

private fun RawContact.toVCard(): String = buildString {
    appendLine("BEGIN:VCARD")
    appendLine("VERSION:3.0")
    appendLine("FN:${escapeVCard(name.ifBlank { "Без имени" })}")
    if (organization.isNotBlank()) appendLine("ORG:${escapeVCard(organization)}")
    phones.forEach { appendLine("TEL:${escapeVCard(it)}") }
    emails.forEach { appendLine("EMAIL:${escapeVCard(it)}") }
    appendLine("END:VCARD")
}

private fun escapeVCard(value: String): String =
    value.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace("\n", "\\n")
