plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidKmpLibrary) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.sqldelight) apply false
    alias(libs.plugins.spotless)
}

// Rules switched off here keep the code in the style Android Studio produces.
val ktlintOverrides =
    mapOf(
        "ktlint_code_style" to "intellij_idea",
        "ktlint_standard_multiline-expression-wrapping" to "disabled",
        "ktlint_standard_chain-method-continuation" to "disabled",
        "ktlint_standard_function-expression-body" to "disabled",
        "ktlint_class_signature_rule_force_multiline_when_parameter_count_greater_or_equal_than" to "unset",
        "ktlint_function_signature_rule_force_multiline_when_parameter_count_greater_or_equal_than" to "unset",
        "ktlint_function_naming_ignore_when_annotated_with" to "Composable",
        "compose_allowed_composition_locals" to "LocalExtendedColors,LocalSpacing,LocalAmountTypography",
    )

spotless {
    kotlin {
        target("**/src/**/*.kt")
        targetExclude("**/build/**")
        ktlint(libs.versions.ktlint.get())
            .editorConfigOverride(ktlintOverrides)
            .customRuleSets(listOf("io.nlopez.compose.rules:ktlint:${libs.versions.compose.rules.get()}"))
    }
    kotlinGradle {
        target("*.gradle.kts", "*/*.gradle.kts")
        ktlint(libs.versions.ktlint.get()).editorConfigOverride(ktlintOverrides)
    }
    format("misc") {
        target("**/*.md", "**/*.sq", "**/*.sql", "**/*.toml", ".gitignore", ".editorconfig")
        targetExclude("**/build/**", "**/node_modules/**")
        trimTrailingWhitespace()
        endWithNewline()
    }
}
