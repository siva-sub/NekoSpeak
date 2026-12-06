package com.nekospeak.tts.data

import android.content.Context
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/**
 * Gradium phonon-voices (Apache-2.0). Metadata pinned; no weights ship or download automatically.
 */
object PhononLibrary {
    const val REVISION = "0ee17205f254b5abc43b266c8a0f215565c352f7"
    const val BYTES = 256136

    data class Entry
    internal constructor(
        val id: String,
        val name: String,
        val locale: String,
        val sha256: String,
        val gender: String,
    ) {
        val language
            get() = if (locale == "characters") "en" else locale.substringBefore('-')

        val multiId
            get() = "phmulti:${if(locale=="characters") "en-us" else locale}:$id"

        val localId
            get() = "phonon:en:c" + sha256.take(32)

        val group
            get() =
                when (locale) {
                    "en-us" -> "US English"
                    "en-gb" -> "UK English"
                    "characters" -> "Character"
                    else ->
                        java.util.Locale.forLanguageTag(locale)
                            .getDisplayName(java.util.Locale.ENGLISH)
                }
    }

    val entries =
        listOf(
            Entry(
                "NbpkqMVS3CJeq2j8",
                "Zoey",
                "en-us",
                "97c7f8c253413574406ab80dd23f49c3ebb2517163b00a9bf86b9c4cf43e7e23",
                "female",
            ),
            Entry(
                "NIWIOv5vTi5eRMj8",
                "Juniper",
                "en-us",
                "444378eb06b7c492b86e8fc7d13e4db1a3c0cf3e68891a960bf6f0a41a13ef35",
                "female",
            ),
            Entry(
                "vjFyp2BcCyTlUmYb",
                "Everly",
                "en-us",
                "958ea94da14f46dd48c7f64adac11ed2ad2aa45f7ccd165dfebab5272664402e",
                "female",
            ),
            Entry(
                "4SZHfMpw-p46Ywgs",
                "Harper",
                "en-us",
                "6b3da6e2d796a20c51af892c482bd6509fb88267a221aff83c870843dee2a123",
                "female",
            ),
            Entry(
                "bXwrkHhURL1VFJdG",
                "Hadley",
                "en-us",
                "a879938aa9a2df0a8220bdadef88137929f71e887bd91e7db205bd5fa11661d2",
                "female",
            ),
            Entry(
                "nGzMHMPAWGaJFHOo",
                "Delia",
                "en-us",
                "a0c3dcb91b2247eca56536be9ae8e8becc1c807b1136c5fe101552d6a155b24a",
                "female",
            ),
            Entry(
                "LMDIYE0Oa377Qh6Z",
                "Easton",
                "en-us",
                "45c582673cb20edb04ddcca2b5a8865ddfb0a82599efadb269021e87d20fbdd4",
                "male",
            ),
            Entry(
                "40QrMVgAxFiUnP9f",
                "Micah",
                "en-us",
                "0de1098d1051686a138d068e83ff09deb5053328bc74ec9541a1fdb90bfc24da",
                "male",
            ),
            Entry(
                "0zLApsZfVLLNaEGl",
                "Trevor",
                "en-us",
                "dc1341c8937af5534e6bbcc5c0fc5e7c10312229b59061228074f93683fe2261",
                "male",
            ),
            Entry(
                "_6Aslh2DxfmnRLmP",
                "Russell",
                "en-us",
                "beae9e4030efce0a935fcb0f807dc0784d598bcaa87ad4aacb047436b1eaa411",
                "male",
            ),
            Entry(
                "qIxlZ7Ei8KvWlyQH",
                "Preston",
                "en-us",
                "6e04b84d3ae8751b22bca0a4f63936f9cb648f4f2182b2d0788071ea1c0b68a1",
                "male",
            ),
            Entry(
                "d9XCyhjo4JhkHF1d",
                "Miles",
                "en-us",
                "eab20e4f159b48cfbc01b1885804e24f681f80e7a64f909182763a4e3361bee8",
                "male",
            ),
            Entry(
                "6PWnV0Nq4wu7RVBT",
                "Maeve",
                "en-gb",
                "56494ee67d533ad227ff0dfd0b1c13ff5aa91f1ad6e596e66c2986ba3005e844",
                "female",
            ),
            Entry(
                "GgfEkEJtxZR7gnpy",
                "Freya",
                "en-gb",
                "eb3cd47418349e618408c16bea7153988b3ad04b41a6033039dd474a9a4dcd23",
                "female",
            ),
            Entry(
                "uem82D50GRv2Dwma",
                "Pippa",
                "en-gb",
                "d41a8f01d6e33450f1ce062d332914da10beee99e585dab531750706f187c48a",
                "female",
            ),
            Entry(
                "y9bQqIDnyxwqK01t",
                "Elodie-Rose",
                "en-gb",
                "21eade9d83b2e66b9364e1b6cd999a3a6704c000a71f27f34e05ace5cdfd58bb",
                "female",
            ),
            Entry(
                "gDT1nz7Ie36ZhL-C",
                "Imogen",
                "en-gb",
                "1980ab3c35fa98a25b5f3b5e643fd852e14ca8a12a4a26b06aaf1abf2a8c68b1",
                "female",
            ),
            Entry(
                "m9MxpY6IUGXtWp76",
                "Lottie",
                "en-gb",
                "a906ebf17e43fded12b3d6bd077abb2df33bc86eff51c1beeb82e5d416527db3",
                "female",
            ),
            Entry(
                "X6NceqF285Gr04gb",
                "Alfie",
                "en-gb",
                "4de75497fff3030168e8aa6dca23ffeb332b1bc8c25d0bf3507ceadac953ae9c",
                "male",
            ),
            Entry(
                "YyKcxPG7iIgS3jsK",
                "Hugh",
                "en-gb",
                "3169d74b47a54d1eb15e4c243f56393abe9fe90c7e1c308ecf96ee67618b152a",
                "male",
            ),
            Entry(
                "zUCxzrOrugTSis03",
                "Edwin",
                "en-gb",
                "ff1d0735b8b45710462b1d1f846da040f970c6eb62c7c2f36dbfb8e5bde74f1e",
                "male",
            ),
            Entry(
                "JOW0vchyswkQUMDS",
                "Spencer",
                "en-gb",
                "cc9ac1107b0ffce282374a19beb7bfa95847724e6b7afbac991b4ae4277d5e6d",
                "male",
            ),
            Entry(
                "dME3IWyZBvmh1n1q",
                "Toby",
                "en-gb",
                "09ab315c7f4b72b4d71e66cb756184cedfb1f14d222d096e115bf95bfe7b29dc",
                "male",
            ),
            Entry(
                "Zn7g6NxLqXlJb7Qi",
                "Teddy",
                "en-gb",
                "baea0ea9506f3237a5ebfc61afb7c72dbd189c5603b199ef42fbb00dbda379e0",
                "male",
            ),
            Entry(
                "b6FvJAiokjdqIti4",
                "Noa",
                "es-es",
                "0bc37938a306a35f6c9f8ea53ccca14c5fc8b5575850f0cd15b352f4c3ce826e",
                "female",
            ),
            Entry(
                "3p0eIGbkmny71GlA",
                "Lucía-Sol",
                "es-es",
                "275928c11b3c8b02e51c72653d060433e1d73a01458ef21b18e9a7f5cbd5205c",
                "female",
            ),
            Entry(
                "c9wqBDmQiBie5q6Y",
                "Candela",
                "es-es",
                "4857d013c7502e4d074778b17122e85919bffa52741a0072e412dd3926853dcb",
                "female",
            ),
            Entry(
                "rmLBOdHrfkFym9MM",
                "Celia",
                "es-es",
                "6ed37f47fe59674b0c9f2c099ab983d4a847ca14d09aedf80f1608a11148c757",
                "female",
            ),
            Entry(
                "u2UscyAnHilpiwmf",
                "Alba",
                "es-es",
                "edd14cc89944ec7a9b1a87cc6be6f371f1a56791d344d921f850e2106e6dee9e",
                "female",
            ),
            Entry(
                "4701YgRXjkBcg6sL",
                "Alicia",
                "es-es",
                "74c6bf732b76478e77072d21feca13b0bf0c664eccd2186902a63ba0d9effe59",
                "female",
            ),
            Entry(
                "jvPx8j8zLGQ3utZz",
                "Marcos",
                "es-es",
                "be8c5f329070f40c39007bea13cee9503fe71599704cfe55c67d6eb51f5e6eb2",
                "male",
            ),
            Entry(
                "tIjCgP8v3RY8UpgM",
                "Borja",
                "es-es",
                "fc8828dcdad4a09b7066b9008b108b77976ec4880d531da7761ded9a431bd208",
                "male",
            ),
            Entry(
                "t-_TS1e-0GzDAX02",
                "Iker",
                "es-es",
                "25c6df91a261bcb96d9e5152c9b0988398859c0e6f4ee5f08dd577fd3bd0300d",
                "male",
            ),
            Entry(
                "fghJGlv90qu8OJ36",
                "Nuno",
                "es-es",
                "60656e9cd518454850a7e6ecacb953572a4a23f0a358fe3b4fb946b67f6bf934",
                "male",
            ),
            Entry(
                "Ejb29qHnSOK0cIHY",
                "Izan",
                "es-es",
                "471332253b2f76c406e395230453a7a737708cca18461237cfce0239430cb071",
                "male",
            ),
            Entry(
                "FaLVVqpFQcDOtq45",
                "Guillermo",
                "es-es",
                "31a3837cc6705f37f95c27282ebeba71609b32204622245a6436258cd3d3497d",
                "male",
            ),
            Entry(
                "Sx8m6WdXBG06zwZT",
                "Rebeca",
                "es-mx",
                "8756dddf95fa449d0e5a8649c6a242a460329c53e2f870bbe6ed744d0573a251",
                "female",
            ),
            Entry(
                "s58clrg2fe0MO7Y-",
                "Regina",
                "es-mx",
                "ab923d4fd9ed09954e3a91c61780bcd536f5bb5787e1d0541cb6ff56dd7ff531",
                "female",
            ),
            Entry(
                "evfxKSxpDIhmsNoq",
                "Danae",
                "es-mx",
                "549f2a8dec851b967edbbd67b29d2da0799eec9ec2fefb5b0ec8aa99436d3eea",
                "female",
            ),
            Entry(
                "KJpIQlbYrZPA4aLq",
                "Azucena",
                "es-mx",
                "b5bcbbce39a6332b2f79067be19688753c28c1fc4053bf41fd4608d54c24e1ee",
                "female",
            ),
            Entry(
                "qG5BXOJYrKEnXLIX",
                "Jimena",
                "es-mx",
                "3d5590357dbd87b697a14573bbdc1f29e2abc5b6cd8a5e9ed3c98e325dede435",
                "female",
            ),
            Entry(
                "VDwnGxAo68C8U8vC",
                "Ximena",
                "es-mx",
                "ccb1b88e3899db1cb7ba71007d08ed56dd743882214f0495b67feab89850ffe0",
                "female",
            ),
            Entry(
                "F05gqkzX7WhKVpSL",
                "Lalo",
                "es-mx",
                "08159aad0d92cb391361abaf8c4bf6ac0d8358ab1514cce8cf5c89b448395ce5",
                "male",
            ),
            Entry(
                "ax7dW1XB0eiMfHgO",
                "Aldo",
                "es-mx",
                "128eeba9b5f5c6d336e1246ae20a40765fba8e5ac268aafa691b98bce1e0acfd",
                "male",
            ),
            Entry(
                "ALczEazoF4n6PmGl",
                "Yael",
                "es-mx",
                "f4ebe6b59ebfa09339cb4c15c9c8f0af72fb6cecd9feb1f550dee0d95c8092c1",
                "male",
            ),
            Entry(
                "G5HLUsQd659UtRe7",
                "Ulises",
                "es-mx",
                "fba1a4349c3c86aabc58d6570a82fac0ed643e5e7aa97b52a3ede6b792e6d420",
                "male",
            ),
            Entry(
                "BkuASiOJRrJEB5qA",
                "Leonel",
                "es-mx",
                "d32ad93e71b8c726a8f1aac62f276db82346fc1a74a02cfc18ce2b867cf20a07",
                "male",
            ),
            Entry(
                "PwgPEaweQILZdGc4",
                "Nico",
                "es-mx",
                "91af1c0e9233b3069fab26eabd191e6be4d7825eff5d5e1ce3034fbd8f7fcf24",
                "male",
            ),
            Entry(
                "2A2fFf8SkDEJ8nzx",
                "Nele",
                "de-de",
                "5d5ad59fdd4642cd162f082873b27f658705a5d8598957d6274b30bf4bd4dc0b",
                "female",
            ),
            Entry(
                "4Mn9VfG2wsLLEzi5",
                "Jette",
                "de-de",
                "720e656aa74cd81729593e0672a6213f5f9e5480bead08321e2a6a327eb8e453",
                "female",
            ),
            Entry(
                "p6Uutkyi3j2iNAUu",
                "Annika",
                "de-de",
                "0a4ec738c4222645f175dca1015686b0a628f100650a5e0ab26e88d0a9b60fd4",
                "female",
            ),
            Entry(
                "MxhgvuHuUER7qjmL",
                "Jule",
                "de-de",
                "05160ccf33ce0e22da9a2eb601e992bc9fc34e2591e22d3af4f07a07f3731cb7",
                "female",
            ),
            Entry(
                "MOrDPn052KUlnKXk",
                "Lotta",
                "de-de",
                "a0f55b29cf02a7bab15a9f8ff961f632e7f7a393b2c69a0ce2c4026e7a9c1742",
                "female",
            ),
            Entry(
                "yadpmqsHVrYC0NJp",
                "Josefine",
                "de-de",
                "f0c5e9b03ec651da1b8ae2d76f23b46381c9943e1e7c7ad434f66a6bb1a16d44",
                "female",
            ),
            Entry(
                "3ZKKapPOvuWFcw9f",
                "Anton",
                "de-de",
                "b645c79148a02f6cd2ef7a6b3658373166e19a9a1c49fb81408be5d79667e6cb",
                "male",
            ),
            Entry(
                "Xn9xDzqSSr4xGTNg",
                "Mirko",
                "de-de",
                "275c9024bf16518fab2c477d4acdc76cad6f2c322ce083ab56238c3856012f57",
                "male",
            ),
            Entry(
                "Kf5m22mROozoMWj3",
                "Mats",
                "de-de",
                "1cd9e5471568fe905906742568b5d3d2e89cdac1fa8b8272780d984d7d54ec9a",
                "male",
            ),
            Entry(
                "yyS1KYWs6mXoEw7D",
                "Henrik",
                "de-de",
                "4a1bea252ee32f44dff1852894a521bb5de0b58a3ba5f18011c84aab0ad45916",
                "male",
            ),
            Entry(
                "20zdyYrQPzKlCwkk",
                "Leon",
                "de-de",
                "28af62a4ed8af73b560dd5f78f48045969a74306f2d85aedcb4c820025f74870",
                "male",
            ),
            Entry(
                "R3uU1GTAZJotUhUs",
                "Mika",
                "de-de",
                "36840305b88f217cc20e153276eaaf74718e5e2b50ac05f0dd6c4606b0d576a2",
                "male",
            ),
            Entry(
                "FXxJ9mANRq6BCTX5",
                "Noémie",
                "fr-fr",
                "9f575447f6908727214c2a855e0e33a7c316e9360a0d8b66c6ccaa8f6e15dade",
                "female",
            ),
            Entry(
                "ZeSg853xFACESHHI",
                "Coralie",
                "fr-fr",
                "21dd67c10f307aa48e1187f48159bb3d41b07d0cd17a3e6366efd508e6fe83a6",
                "female",
            ),
            Entry(
                "0fvH6XAKvA748v2v",
                "Tiphaine",
                "fr-fr",
                "5646677e9cf4a517e8cc316f94a34e18fa987e224925d916d6fe13396579b95b",
                "female",
            ),
            Entry(
                "s048cR1l2Jmu4k3B",
                "Maëlys",
                "fr-fr",
                "f7b80c03210e3fd736de6596586305e9b7eb0e615047dd1cbb1b58fc3f92985f",
                "female",
            ),
            Entry(
                "TUk4X11S6UytB3G6",
                "Orianne",
                "fr-fr",
                "cae40431c178258727313c8c4f7c037645ece7fc2f4287644cc7a7138ca4e90c",
                "female",
            ),
            Entry(
                "YhIHaAfQ0cQPDV9R",
                "Solène",
                "fr-fr",
                "fbed904e1c25c3410db4adc28b8e27686c9fd9d61353a02a23bcd1a6da054280",
                "female",
            ),
            Entry(
                "Tek4tJXiX6_yvXq7",
                "Augustin",
                "fr-fr",
                "0106f9a0d53685471695a76827f7912e6c890f21fea10b5e5160379da38ffe5b",
                "male",
            ),
            Entry(
                "aXMVwiUhITMrwPzd",
                "Arnaud",
                "fr-fr",
                "22421f1fbb25d325eabc351500fed2e92c53b54facc4bc97ba3bc6cc6e75e42c",
                "male",
            ),
            Entry(
                "YKeBw3OV1RgpdhLh",
                "Jules",
                "fr-fr",
                "16c1df0d46be869159d4a40c81b888eaa8dbc494045e57b24d293384149f008e",
                "male",
            ),
            Entry(
                "rqqeErpASHVQXHDd",
                "Baptiste",
                "fr-fr",
                "cce882370d25a3c4d29cb226af218a44274674805e7091447d27d3ad61bb25b3",
                "male",
            ),
            Entry(
                "LIv4NaG8ay4Mhqtd",
                "Lucien",
                "fr-fr",
                "4f7f904c976c0b493e9d42654dc81d4f9e686b986fbb3a7d511a7dcc41c7dea6",
                "male",
            ),
            Entry(
                "biuhvu17TxVKOcyy",
                "Marius",
                "fr-fr",
                "a859356200a33faf75c591d24fc0fbb998aa66b53c2120f392ef6305d824ec9d",
                "male",
            ),
            Entry(
                "KgC2Nqnjj48NUiyV",
                "Manuela-Lu",
                "pt-br",
                "f6b455eec3ad536c2c8b7b2f18a5620cb46ebf7576a040299fce4de6376ad3a3",
                "female",
            ),
            Entry(
                "CtNvKUUMrx1h56ih",
                "Isadora",
                "pt-br",
                "ad6f5ca7df38abbb15b85a09613b14ebd76d70108d5420e6f21486a6a10154c9",
                "female",
            ),
            Entry(
                "K8mj96kYHMy8q3Hb",
                "Débora",
                "pt-br",
                "00d4323db427bb68d8b6eed15b1294840e2037bcabc1d6fe6385191efae414b0",
                "female",
            ),
            Entry(
                "6k6cRt7QJfm5ChrH",
                "Rafaela",
                "pt-br",
                "96ca40ceb24b3cbbff9868c6a920f6c7ff3d471b76698d8cd8b7c542c38d814f",
                "female",
            ),
            Entry(
                "sGCMzFIA53ppIngM",
                "Clarice",
                "pt-br",
                "edbfd1498e78dab5a1f707c4ff5a169e887741abf4e78d2e9759d242cd32b25c",
                "female",
            ),
            Entry(
                "gOc90Rjmv5CobHCj",
                "Flávia",
                "pt-br",
                "f6e911481dd0bd60a36d77c1883f2f237b5b78275615498764a07456e8685c7c",
                "female",
            ),
            Entry(
                "NuUr_x5V90hSHzCJ",
                "Davi",
                "pt-br",
                "593c8c56619008116b30d7ad1bae5433d6834060b5b757e51799574601badd99",
                "male",
            ),
            Entry(
                "l7520SIXi14iEamd",
                "Igor",
                "pt-br",
                "044d37978b68c5363e0fda99873c9f657323c350d8351b4d266bf03b2f839c30",
                "male",
            ),
            Entry(
                "6HftnVU1XqVBJS8t",
                "Kauã",
                "pt-br",
                "b0c3223c6de2597e3eef285e9def7998e9861b2056ee4784cddb29174bfc4dc4",
                "male",
            ),
            Entry(
                "mWgyMRkFED70QxQv",
                "Vitor",
                "pt-br",
                "8732e9ed54a3380cf864152d3adfd0ed056af85f5e2f468395244a51a923842e",
                "male",
            ),
            Entry(
                "JYtmeaysoaR0Wybf",
                "Otávio",
                "pt-br",
                "2450c247061a20c202f63caabe4594379a8fc8599f9fcbb28642a2dd3d247ad1",
                "male",
            ),
            Entry(
                "qDeAnE4L4bk0BRz1",
                "Marcelo",
                "pt-br",
                "842930df459e1d636cdd3414cd60ab2631ebfdff29460a922415e506b1cc5ed1",
                "male",
            ),
            Entry(
                "gfP44RlHwr2kEwk7",
                "Bryony",
                "en-gb",
                "bcc207a73b7885e45b49ab633d3377a10158292e3a7cef9cd6764ad107f1cb9b",
                "female",
            ),
            Entry(
                "qtPlUYAZ4EJDuWMm",
                "Ninon",
                "fr-fr",
                "250af13c97fdc3519ccde9c8d5e1ae1953f8ad365fc7d736aa5eae2ad2e14473",
                "female",
            ),
            Entry(
                "EQcQFGkYfMn5YJgx",
                "Nerea",
                "es-es",
                "c419a49606182c98e06c369d0cfb9b66cc0f16bfdbc70490fa7daf2289144986",
                "female",
            ),
            Entry(
                "Adoh4wA9tp5QXJi9",
                "Svea",
                "de-de",
                "0179a71e0aa1e89320ed35da4c6dea30384f98d24ee931517916742ccf7e6002",
                "female",
            ),
            Entry(
                "4iKxBtHBRzr1YOph",
                "Lilou",
                "fr-fr",
                "c93483af64a9dd990e42264d2b6bb68909fcdff66873945acf7701e501d6e849",
                "female",
            ),
            Entry(
                "Vvakv7iWZCUrBooR",
                "Hélène",
                "fr-fr",
                "a8c97074fdb4044fc8da2873bdccd8b2a64beeedab859d241d5fc11c0c400aad",
                "female",
            ),
            Entry(
                "xPDpsV3F592srkjA",
                "Captain Silas Blackwater",
                "characters",
                "a09f615b0084980ebc4076d71550bf73ccd8d4df076bbbee4a9beb523a1379d9",
                "Neutral",
            ),
            Entry(
                "nOykTmcH9ydsGGIc",
                "Morwenna of the Deep",
                "characters",
                "2ff2db91e70648623df8d42c0dcd7c336b2f14cb4362d602a20f292a4d862154",
                "Neutral",
            ),
            Entry(
                "lX3LavMNdlIbgEHH",
                "Old Mortlake",
                "characters",
                "d3f9429205e5906dcd3c78edaf7c9d5148c7e389e34c82c86f72f154adb5d923",
                "Neutral",
            ),
            Entry(
                "dGyGDKo2osj7h3s7",
                "Azgorath",
                "characters",
                "83900e020c14946426614c6553c5a138ba6277e1aaa69832223bd0f0f8b73893",
                "Neutral",
            ),
            Entry(
                "cXoIXJ2llS8S0WOW",
                "Fennick the Young Elf",
                "characters",
                "a05944e4c69d61d10d66f689175ba0b081930df2d77b22f04d00ac40d3d69ecb",
                "Neutral",
            ),
            Entry(
                "GXaSqMEmOg12OIYb",
                "The Thing Under the Stairs",
                "characters",
                "bfa37bac98aefbb9de80f792c47d01a0f9e3b94e73776169040c249c8b722759",
                "Neutral",
            ),
            Entry(
                "xO8xQo3BrB8FuI6J",
                "Vyrmathrax the Ancient",
                "characters",
                "63ab4b15427844a804480a1603774262e8903dee33cb279e2749860dbfaedd10",
                "Neutral",
            ),
            Entry(
                "cYtsRSxV5q9IMehn",
                "Grub the Ogre",
                "characters",
                "b30fa847686ec1eb6be8c5bea4b6a5c5076ea66c3ff053cf98210a155d8aad1e",
                "Neutral",
            ),
            Entry(
                "gSgG5Tor0GPEnqzC",
                "Master Aldric",
                "characters",
                "a83430cc022b85c83753f859f9e44f406651646dab994fced8ef7a9a88005971",
                "Neutral",
            ),
            Entry(
                "NIWoEurJHMJjyUTe",
                "The Snow Queen",
                "characters",
                "bc8a8fcb95bb4f32d2d4376aa69d81b186b3ba2f8e9b6cb6a403b2b194590e85",
                "Neutral",
            ),
            Entry(
                "y2eiKxtQo2B67deU",
                "Sir Bramwell",
                "characters",
                "b3cea6789aeb58822af16ba08c4e5105d7febb840dcb67b47f426c19d1a8f209",
                "Neutral",
            ),
            Entry(
                "QXNr0SvkukLB4wPq",
                "Fairy Godmother",
                "characters",
                "f390c09f5e279c0f2171995a534b92f5ca5c83443906879da68fc27445f89d89",
                "Neutral",
            ),
        )

    const val MULTI = "phonon_multi_onnx"
    val starters = entries.filter {
        it.id in
            setOf(
                "NbpkqMVS3CJeq2j8",
                "t-_TS1e-0GzDAX02",
                "FXxJ9mANRq6BCTX5",
                "2A2fFf8SkDEJ8nzx",
                "KgC2Nqnjj48NUiyV",
            )
    }
    private val byVoice = entries.associateBy { it.multiId }

    fun entry(voice: String) = byVoice[voice]
    fun isCustomVoice(voice:String)=PrivatePhononVoices.idPattern.matches(voice)
    fun addCustom(context:Context,file:java.io.File,name:String,language:String)=PrivatePhononVoices.add(context,file,name,language)
    fun removeCustom(context:Context,voice:String)=PrivatePhononVoices.remove(context,voice)
    fun customName(context:Context,voice:String)=PrivatePhononVoices.entry(context,voice)?.name

    private fun multiFile(c: Context, e: Entry) =
        java.io.File(c.filesDir, "phonon_voice_library/${e.id}.safetensors")

    fun voiceFile(context: Context, voice: String): java.io.File {
        if(isCustomVoice(voice))return PrivatePhononVoices.file(context,voice)
        val e = requireNotNull(entry(voice)) { "Unknown Phonon voice" }
        val dest = multiFile(context, e)
        if (!dest.isFile && e in starters)
            context.assets.open("gradium_voices/${e.id}.safetensors").use {
                install(context, e, it, true)
            }
        require(dest.isFile) { "Download ${e.name} in the Phonon voice library" }
        return dest
    }

    fun available(c: Context) = if (DistributionModels.offlineOnly) emptyList() else
        entries.filter { it in starters || multiFile(c, it).isFile } + PrivatePhononVoices.list(c)

    fun acquire(context: Context, entry: Entry, multi: Boolean = false): String {
        check(!DistributionModels.offlineOnly) { "Phonon voices are not available in this build" }
        if (multi && installed(context, entry, true)) {
            voiceFile(context, entry.multiId)
            return entry.multiId
        }
        require(entry in entries)
        if (!multi && installed(context, entry)) return entry.localId
        if (!multi && entry in starters) return context.assets.open("gradium_voices/${entry.id}.safetensors").use { install(context,entry,it,false) }
        val conn =
            URL(
                    "https://huggingface.co/sivasub987/nekospeak-phonon-offline/resolve/a1340bcc7c2b4fa7cd5c59f5f6dfe5c89630299b/voices/${entry.id}.safetensors",
                )
                .openConnection() as HttpsURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        try {
            require(conn.responseCode == 200) {
                "Could not download this voice (HTTP ${conn.responseCode})."
            }
            return conn.inputStream.use { install(context, entry, it, multi) }
        } finally {
            conn.disconnect()
        }
    }

    fun installed(context: Context, entry: Entry, multi: Boolean = false) =
        if (DistributionModels.offlineOnly) false
        else if (multi) entry in starters || multiFile(context, entry).isFile
        else NativeCloneVoices.name(context, PhononImport.ID, entry.localId) != null

    internal fun install(
        context: Context,
        entry: Entry,
        input: InputStream,
        multi: Boolean = false,
    ): String {
        require(entry in entries)
        val bytes = ByteArray(BYTES)
        java.io.DataInputStream(input).readFully(bytes)
        require(
            input.read() == -1 &&
                MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                    "%02x".format(it)
                } == entry.sha256,
        ) {
            "Voice file did not match the official catalog."
        }
        if (multi) {
            val dest = multiFile(context, entry)
            dest.parentFile!!.mkdirs()
            val tmp = java.io.File.createTempFile("voice-", ".pending", dest.parentFile)
            try {
                tmp.writeBytes(bytes)
                check(tmp.renameTo(dest) || dest.isFile)
                return entry.multiId
            } finally {
                tmp.delete()
            }
        }
        require(entry.language == "en")
        return NativeCloneVoices.addLibraryVoice(context, entry, bytes)
    }
}
