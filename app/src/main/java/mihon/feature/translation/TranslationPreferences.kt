package mihon.feature.translation

import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum
import tachiyomi.i18n.MR

@Inject
@SingleIn(AppScope::class)
class TranslationPreferences(
    preferenceStore: PreferenceStore,
) {

    val engine: Preference<TranslationEngine> = preferenceStore.getEnum(
        "pref_translation_engine",
        TranslationEngine.GOOGLE,
    )

    /** A language tag, such as pt-BR. */
    val targetLanguage: Preference<String> = preferenceStore.getString("pref_translation_target_language", "pt-BR")

    val geminiApiKey: Preference<String> = preferenceStore.getString(
        Preference.privateKey("translation_gemini_api_key"),
        "",
    )

    /** Whether the reader shows a chapter's translated pages, when it has them, instead of the original ones. */
    val showTranslation: Preference<Boolean> = preferenceStore.getBoolean("pref_translation_show", true)
}

enum class TranslationEngine(val titleRes: StringResource) {
    GOOGLE(MR.strings.translation_engine_google),
    ML_KIT(MR.strings.translation_engine_ml_kit),
    GEMINI(MR.strings.translation_engine_gemini),
}
