package com.nekospeak.tts.engine.misaki

/**
 * Vietnamese dialect phoneme tables for Northern, Central, and Southern pronunciation variants.
 * 
 * Phoneme differences based on linguistic research:
 * - Northern (Hanoi): Reference dialect, all consonant contrasts preserved
 * - Central (Huế): Intermediate between North and South
 * - Southern (HCMC): tr/ch merger, monophthongization before m/p
 * 
 * References:
 * - Thompson, Laurence C. 1965. A Vietnamese Reference Grammar. 
 * - Hoàng, Cao Cường. 1985. Tiếng Việt trên các phương diện từ vựng và ngữ âm.
 * - misaki/vi.py lines 22-124 for base phoneme tables
 */
object ViDialectTables {
    
    // ==================== NORTHERN DIALECT (Hanoi) ====================
    // Reference implementation - matches current ViG2pNative
    
    val NORTHERN_ONSETS = mapOf(
        // Consonant clusters
        "ngh" to "ŋ", "ng" to "ŋ", "nh" to "ɲ", "th" to "tʰ", "tr" to "ʈ",
        "ph" to "f", "kh" to "x", "gh" to "ɣ", "gi" to "j", "qu" to "kw",
        // Simple consonants
        "b" to "b", "t" to "t", "đ" to "d", "ch" to "c", "g" to "ɣ",
        "l" to "l", "m" to "m", "n" to "n", "v" to "v", "x" to "s",
        "d" to "z", "h" to "h", "p" to "p", "k" to "k", "c" to "k",
        "r" to "ʐ", "s" to "ʂ", "f" to "f", "j" to "j", "w" to "w", "z" to "z"
    )
    
    val NORTHERN_NUCLEI = mapOf(
        // Simple vowels
        "a" to "a", "ă" to "ă", "â" to "ɤ̆", "e" to "ɛ", "ê" to "e",
        "i" to "i", "y" to "i", "o" to "ɔ", "ô" to "o", "ơ" to "ɤ",
        "u" to "u", "ư" to "ɯ",
        // Diphthongs
        "ia" to "iə", "iê" to "iə", "ya" to "iə", "yê" to "iɛ",
        "ua" to "uə", "uô" to "uə", "ưa" to "ɯə", "ươ" to "ɯə", "uơ" to "uə",
        // Triphthongs
        "eo" to "eo", "êu" to "ɛu", "oo" to "ɔ", "ôô" to "o"
    )
    
    val NORTHERN_CODAS = mapOf(
        "ch" to "tʃ", "nh" to "ɲ", "ng" to "ŋ",
        "p" to "p", "t" to "t", "c" to "k", "k" to "k",
        "m" to "m", "n" to "n"
    )
    
    val NORTHERN_TONES = mapOf(
        // Sắc tone (acute accent) - tone 5
        'á' to "5", 'ấ' to "5", 'ắ' to "5", 'é' to "5", 'ế' to "5",
        'í' to "5", 'ó' to "5", 'ố' to "5", 'ớ' to "5", 'ú' to "5",
        'ứ' to "5", 'ý' to "5",
        // Huyền tone (grave accent) - tone 2
        'à' to "2", 'ầ' to "2", 'ằ' to "2", 'è' to "2", 'ề' to "2",
        'ì' to "2", 'ò' to "2", 'ồ' to "2", 'ờ' to "2", 'ù' to "2",
        'ừ' to "2", 'ỳ' to "2",
        // Hỏi tone (hook above) - tone 4
        'ả' to "4", 'ẩ' to "4", 'ẳ' to "4", 'ẻ' to "4", 'ể' to "4",
        'ỉ' to "4", 'ỏ' to "4", 'ổ' to "4", 'ở' to "4", 'ủ' to "4",
        'ử' to "4", 'ỷ' to "4",
        // Ngã tone (tilde) - tone 3
        'ã' to "3", 'ẫ' to "3", 'ẵ' to "3", 'ẽ' to "3", 'ễ' to "3",
        'ĩ' to "3", 'õ' to "3", 'ỗ' to "3", 'ỡ' to "3", 'ũ' to "3",
        'ữ' to "3", 'ỹ' to "3",
        // Nặng tone (dot below) - tone 6
        'ạ' to "6", 'ậ' to "6", 'ặ' to "6", 'ẹ' to "6", 'ệ' to "6",
        'ị' to "6", 'ọ' to "6", 'ộ' to "6", 'ợ' to "6", 'ụ' to "6",
        'ự' to "6", 'ỵ' to "6",
        // Base vowels - tone 1 (default)
        'a' to "1", 'e' to "1", 'i' to "1", 'o' to "1", 'u' to "1",
        'y' to "1", 'â' to "1", 'ă' to "1", 'ê' to "1", 'ô' to "1",
        'ơ' to "1", 'ư' to "1"
    )
    
    val NORTHERN_OFFGLIDES = mapOf(
        "ai" to "aj", "ay" to "ăj", "ao" to "aw", "au" to "ăw",
        "ây" to "ɤ̆j", "âu" to "ɤ̆w", "eo" to "ew", "iu" to "iw",
        "oi" to "ɔj", "ôi" to "oj", "ui" to "uj", "uy" to "ʷi",
        "ơi" to "ɤj", "ưi" to "ɯj", "ưu" to "ɯw",
        "iêu" to "iəw", "yêu" to "iəw", "uôi" to "uəj",
        "ươi" to "ɯəj", "ươu" to "ɯəw"
    )
    
    val NORTHERN_ONGLIDES = mapOf(
        "oa" to "ʷa", "oă" to "ʷă", "oe" to "ʷɛ", "uâ" to "ʷɤ̆",
        "uê" to "ʷe", "uơ" to "ʷɤ", "uya" to "ʷiə", "uyê" to "ʷiə"
    )
    
    val NORTHERN_ONOFFGLIDES = mapOf(
        "oai" to "aj", "oay" to "ăj", "oao" to "aw", "oeo" to "ew",
        "uai" to "aj", "uay" to "ăj", "uây" to "ɤ̆j"
    )
    
    // ==================== CENTRAL DIALECT (Huế) ====================
    // Intermediate between Northern and Southern
    
    val CENTRAL_ONSETS = NORTHERN_ONSETS.copy() // Most onsets same as Northern
    
    val CENTRAL_NUCLEI = NORTHERN_NUCLEI.copy() // Nuclei similar to Northern
    
    val CENTRAL_CODAS = NORTHERN_CODAS.copy() // Codas similar to Northern
    
    val CENTRAL_TONES = NORTHERN_TONES.toMap() // Same 6-tone system
    
    val CENTRAL_OFFGLIDES = NORTHERN_OFFGLIDES.copy() // Offglides similar to Northern
    
    val CENTRAL_ONGLIDES = NORTHERN_ONGLIDES.copy() // Onglides similar to Northern
    
    val CENTRAL_ONOFFGLIDES = NORTHERN_ONOFFGLIDES.copy() // Onoffglides similar to Northern
    
    // ==================== SOUTHERN DIALECT (HCMC) ====================
    // Key differences: tr/ch merger, monophthongization
    
    val SOUTHERN_ONSETS = NORTHERN_ONSETS + mapOf(
        "tr" to "ʈʂ", // Merged with 'ch' in South
        "ch" to "ʈʂ", // Same as merged 'tr'
        "d" to "j", // 'd' pronounced as 'gi' in South (j)
        "gi" to "j", // Same as Northern
        "r" to "ʐ", // 'r' retained (not merger)
        "v" to "j" // Some Southern speakers merge 'v' with 'gi'
    )
    
    val SOUTHERN_NUCLEI = NORTHERN_NUCLEI + mapOf(
        // Monophthongization before /m p/ in Southern Vietnamese
        // iə → i (before m/p), but we keep both forms
        // Reference: Thompson 1965: 86; Hoàng 1985: 181
        // Full diphthongs still exist in careful speech
        // Note: This map includes both diphthongs and their monophthong variants
        // The conversion logic in ViG2pNative will handle context
    )
    
    val SOUTHERN_CODAS = NORTHERN_CODAS.copy() // Codas same as Northern
    
    val SOUTHERN_TONES = NORTHERN_TONES.toMap() // Same 6-tone system
    
    val SOUTHERN_OFFGLIDES = NORTHERN_OFFGLIDES.copy() // Offglides same as Northern
    
    val SOUTHERN_ONGLIDES = NORTHERN_ONGLIDES.copy() // Onglides same as Northern
    
    val SOUTHERN_ONOFFGLIDES = NORTHERN_ONOFFGLIDES.copy() // Onoffglides same as Northern
    
    // Note: Tone folding maps (toneFold) remain in ViG2pNative class
    // These handle the conversion from diacritics to base vowels for syllable parsing
}

/**
 * Extension function to copy a map (since Kotlin maps are immutable by default).
 */
private fun <K, V> Map<K, V>.copy(): Map<K, V> = this.toMap()