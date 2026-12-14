package ru.tgwave.stats.domain

object TelegramPackages {

    val knownPackages: Map<String, String> = linkedMapOf(
        "org.telegram.messenger" to "Telegram",
        "org.telegram.messenger.web" to "Telegram Direct",
        "org.telegram.messenger.beta" to "Telegram Beta",
        "org.thunderdog.challegram" to "Telegram X",
        "tw.nekomimi.nekogram" to "Nekogram",
        "com.radolyn.ayugram" to "AyuGram",
        "org.telegram.plus" to "Plus Messenger",
        "uz.unnarsx.cherrygram" to "Cherrygram",
        "it.octogram.android" to "OctoGram",
        "org.forkgram.messenger" to "Forkgram",
        "org.aka.messenger" to "Aka Messenger"
    )

    fun isTelegramPackage(packageName: String?, allowFuzzy: Boolean = true): Boolean {
        if (packageName.isNullOrBlank()) return false
        val normalized = packageName.trim().lowercase()
        if (knownPackages.containsKey(normalized)) return true
        if (!allowFuzzy) return false
        return normalized.contains("telegram") ||
            normalized.contains("nekogram") ||
            normalized.contains("ayugram") ||
            normalized.contains("cherrygram") ||
            normalized.contains("forkgram") ||
            normalized.contains("octogram") ||
            normalized.contains("challegram")
    }

    fun humanName(packageName: String?): String {
        if (packageName.isNullOrBlank()) return "Telegram"
        return knownPackages[packageName.trim().lowercase()] ?: "Telegram"
    }
}
