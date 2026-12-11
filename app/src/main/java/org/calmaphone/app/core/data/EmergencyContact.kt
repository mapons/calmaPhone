package org.calmaphone.app.core.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Emergency / Family contact model for the User Identity card (Calma ID).
 */
data class EmergencyContact(
    val name: String,
    val relationship: String,
    val phoneNumber: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("relationship", relationship)
        put("phoneNumber", phoneNumber)
    }

    companion object {
        fun fromJson(obj: JSONObject): EmergencyContact = EmergencyContact(
            name = obj.optString("name", ""),
            relationship = obj.optString("relationship", ""),
            phoneNumber = obj.optString("phoneNumber", "")
        )

        fun listFromJson(jsonString: String): List<EmergencyContact> = try {
            val array = JSONArray(jsonString)
            val list = mutableListOf<EmergencyContact>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i)
                if (obj != null) {
                    list.add(fromJson(obj))
                }
            }
            list
        } catch (e: Exception) {
            emptyList()
        }

        fun listToJson(contacts: List<EmergencyContact>): String {
            val array = JSONArray()
            contacts.forEach { array.put(it.toJson()) }
            return array.toString()
        }
    }
}
