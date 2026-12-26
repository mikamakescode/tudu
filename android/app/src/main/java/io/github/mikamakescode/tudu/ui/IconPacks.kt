package io.github.mikamakescode.tudu.ui

import io.github.mikamakescode.tudu.R
import io.github.mikamakescode.tudu.data.ThemeMode

/**
 * Tab pictures of their own for some looks, by Tab.key ("chat" is Pigeon Post). A tab that isn't here keeps the usual
 * picture. To add a pack: its files in drawable-nodpi, and its lines here. The web app has the same ones in assets/nav/<look>.
 */
val ICON_PACKS: Map<ThemeMode, Map<String, Int>> = mapOf(
    ThemeMode.Steampunk to mapOf(
        "today" to R.drawable.nav_steampunk_today,
        "week" to R.drawable.nav_steampunk_week,
        "calendar" to R.drawable.nav_steampunk_calendar,
        "projects" to R.drawable.nav_steampunk_projects,
        "kitchen" to R.drawable.nav_steampunk_kitchen,
        "plants" to R.drawable.nav_steampunk_plants,
        "cleaning" to R.drawable.nav_steampunk_cleaning,
        "goals" to R.drawable.nav_steampunk_goals,
        "workouts" to R.drawable.nav_steampunk_workouts,
        "journal" to R.drawable.nav_steampunk_journal,
        "notes" to R.drawable.nav_steampunk_notes,
        "gather" to R.drawable.nav_steampunk_gather,
        "wishes" to R.drawable.nav_steampunk_wishes,
        "prepare" to R.drawable.nav_steampunk_prepare,
        "chat" to R.drawable.nav_steampunk_chat,
    ),
    ThemeMode.Cat to mapOf(
        "today" to R.drawable.nav_cat_today,
        "week" to R.drawable.nav_cat_week,
        "calendar" to R.drawable.nav_cat_calendar,
        "projects" to R.drawable.nav_cat_projects,
        "kitchen" to R.drawable.nav_cat_kitchen,
        "plants" to R.drawable.nav_cat_plants,
        "cleaning" to R.drawable.nav_cat_cleaning,
        "goals" to R.drawable.nav_cat_goals,
        "workouts" to R.drawable.nav_cat_workouts,
        "journal" to R.drawable.nav_cat_journal,
        "notes" to R.drawable.nav_cat_notes,
        "gather" to R.drawable.nav_cat_gather,
        "wishes" to R.drawable.nav_cat_wishes,
        "prepare" to R.drawable.nav_cat_prepare,
        "chat" to R.drawable.nav_cat_chat,
    ),
    ThemeMode.Goose to mapOf(
        "today" to R.drawable.nav_goose_today,
        "week" to R.drawable.nav_goose_week,
        "calendar" to R.drawable.nav_goose_calendar,
        "projects" to R.drawable.nav_goose_projects,
        "kitchen" to R.drawable.nav_goose_kitchen,
        "plants" to R.drawable.nav_goose_plants,
        "cleaning" to R.drawable.nav_goose_cleaning,
        "goals" to R.drawable.nav_goose_goals,
        "workouts" to R.drawable.nav_goose_workouts,
        "journal" to R.drawable.nav_goose_journal,
        "notes" to R.drawable.nav_goose_notes,
        "gather" to R.drawable.nav_goose_gather,
        "wishes" to R.drawable.nav_goose_wishes,
        "prepare" to R.drawable.nav_goose_prepare,
    ),
    ThemeMode.Summer to mapOf(
        "today" to R.drawable.nav_summer_today,
        "week" to R.drawable.nav_summer_week,
        "calendar" to R.drawable.nav_summer_calendar,
        "projects" to R.drawable.nav_summer_projects,
        "kitchen" to R.drawable.nav_summer_kitchen,
        "plants" to R.drawable.nav_summer_plants,
        "cleaning" to R.drawable.nav_summer_cleaning,
        "goals" to R.drawable.nav_summer_goals,
        "workouts" to R.drawable.nav_summer_workouts,
        "journal" to R.drawable.nav_summer_journal,
        "notes" to R.drawable.nav_summer_notes,
        "gather" to R.drawable.nav_summer_gather,
        "wishes" to R.drawable.nav_summer_wishes,
        "prepare" to R.drawable.nav_summer_prepare,
        "chat" to R.drawable.nav_summer_chat,
    ),
)
