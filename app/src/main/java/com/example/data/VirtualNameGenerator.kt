package com.example.data

import java.security.SecureRandom

data class VirtualIdentity(
    val firstName: String,
    val lastName: String,
    val birthDay: Int,
    val birthMonth: Int,
    val birthYear: Int,
    val gender: String
) {
    val fullName: String
        get() = "$firstName $lastName".trim()
}

object VirtualNameGenerator {
    private val random = SecureRandom()

    private val femaleFirstNamesGlobal = listOf(
        "Amina", "Fatima", "Zara", "Nadia", "Sofia", "Maya", "Layla", "Hana",
        "Mariam", "Salma", "Aisha", "Nora", "Sadia", "Tania", "Riya", "Priya",
        "Ananya", "Farah", "Yasmin", "Samira", "Lina", "Chloe", "Emily", "Hannah",
        "Grace", "Olivia", "Ava", "Sienna", "Elena", "Clara", "Khadija", "Mina"
    )

    private val maleFirstNamesGlobal = listOf(
        "Tariq", "Zayd", "Arif", "Hasan", "Rafi", "Omar", "Imran", "Nabil",
        "Karim", "Sami", "Rayhan", "Farhan", "Ayaan", "Adnan", "Bilal", "Hamza",
        "Daniel", "Lucas", "Mason", "Ethan", "Noah", "Liam", "Ryan", "Adam",
        "Yusuf", "Malik", "Ibrahim", "Kofi", "Kwame", "Saeed", "Kabir", "Arman"
    )

    private val southAsianLastNames = listOf(
        "Rahman", "Ahmed", "Hossain", "Islam", "Khan", "Chowdhury", "Hasan", "Sarker",
        "Miah", "Uddin", "Karim", "Akter", "Begum", "Ali", "Siddiqui", "Mahmud"
    )

    private val africanLastNames = listOf(
        "Kouassi", "Diallo", "Traore", "Mensah", "Okafor", "Adeyemi", "Bamba", "Kone",
        "Ndiaye", "Ouattara", "Toure", "Diop", "Camara", "Bello", "Sissoko", "Koffi"
    )

    private val southeastAsianLastNames = listOf(
        "Pratama", "Saputra", "Wijaya", "Santoso", "Hidayat", "Putri", "Sari", "Lestari",
        "Reyes", "Santos", "Cruz", "Nguyen", "Tran", "Pham", "Lim", "Tan"
    )

    private val internationalLastNames = listOf(
        "Miller", "Taylor", "Anderson", "Walker", "Bennett", "Parker", "Brooks", "Carter",
        "Foster", "Morgan", "Reed", "Cooper", "Collins", "Stewart", "Murphy", "Rogers"
    )

    fun generate(countryHint: String? = null): VirtualIdentity {
        val isFemale = random.nextBoolean()
        val firstPool = if (isFemale) femaleFirstNamesGlobal else maleFirstNamesGlobal
        val firstName = firstPool[random.nextInt(firstPool.size)]

        val hint = countryHint.orEmpty().lowercase()
        val lastPool = when {
            hint.contains("bangladesh") || hint.contains("pakistan") || hint.contains("india") -> southAsianLastNames
            hint.contains("ivory") || hint.contains("cote") || hint.contains("nigeria") ||
                hint.contains("ghana") || hint.contains("togo") || hint.contains("benin") ||
                hint.contains("senegal") || hint.contains("kenya") || hint.contains("cameroon") ||
                hint.contains("mali") || hint.contains("burkina") -> africanLastNames
            hint.contains("indonesia") || hint.contains("philippines") ||
                hint.contains("vietnam") || hint.contains("malaysia") -> southeastAsianLastNames
            else -> (southAsianLastNames + africanLastNames + internationalLastNames)
        }

        val lastName = lastPool[random.nextInt(lastPool.size)]
        val birthYear = 1995 + random.nextInt(9) // 1995..2003 (valid adult age)
        val birthMonth = 1 + random.nextInt(12)
        val birthDay = 1 + random.nextInt(28)
        val gender = if (isFemale) "Female" else "Male"

        return VirtualIdentity(
            firstName = firstName,
            lastName = lastName,
            birthDay = birthDay,
            birthMonth = birthMonth,
            birthYear = birthYear,
            gender = gender
        )
    }
}
