package com.wolnerman.calories

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/**
 * v2.22 : zinc (mg) et iode (µg) Ciqual 2025, onglet Nutriment (cumul / moyenne 7 j),
 * recettes et compatibilité des aliments personnels déjà enregistrés.
 */
class V222OligoTest {

    private fun food(name: String): Food =
        foodByName(name) ?: error("aliment absent : $name")

    private fun assertMicro(name: String, zinc: Double?, iodine: Double?, code: String? = null) {
        val f = food(name)
        if (code != null) assertEquals(name, "Ciqual $code", f.source)
        if (zinc == null) assertNull("$name zinc", f.nutrients["zinc"])
        else assertEquals("$name zinc", zinc, f.nutrients["zinc"]!!, 0.0)
        if (iodine == null) assertNull("$name iode", f.nutrients["iodine"])
        else assertEquals("$name iode", iodine, f.nutrients["iodine"]!!, 0.0)
    }

    @Test fun foodCountIsUnchanged() {
        assertEquals(568, BUILTIN_FOODS.size)
        assertEquals(10, NUTRIENTS.size)
        assertTrue(NUTRIENTS.any { it.key == "zinc" && it.unit == "mg" && it.label == "Zinc" })
        assertTrue(NUTRIENTS.any { it.key == "iodine" && it.unit == "µg" && it.label == "Iode" })
    }

    @Test fun zincAndIodineCoverageFromCiqual() {
        val withZinc = BUILTIN_FOODS.count { "zinc" in it.nutrients }
        val withIodine = BUILTIN_FOODS.count { "iodine" in it.nutrients }
        assertEquals(528, withZinc)
        assertEquals(433, withIodine)
        // traces / « < » sont stockées 0, comme le fer (jamais une valeur inventée)
        assertTrue(BUILTIN_FOODS.count { it.nutrients["zinc"] == 0.0 } >= 1)
        assertTrue(BUILTIN_FOODS.count { it.nutrients["iodine"] == 0.0 } >= 1)
    }

    @Test fun officialCiqualValuesOnRepresentativeFoods() {
        // Légumes racines (dont valeurs sous le seuil de quantification → 0)
        assertMicro("Carotte crue", 0.0, 0.0, "20009")
        assertMicro("Betterave rouge crue", 0.35, 0.5, "20091")
        assertMicro("Betterave rouge cuite", 0.29, 0.0, "20003")
        assertMicro("Panais cru", 0.59, 0.3, "20181")
        assertMicro("Radis rouge cru", 0.08, 0.0, "20045")
        assertMicro("Navet cru", 0.27, 3.0, "20064")
        assertMicro("Céleri-rave cru", 0.33, 0.0, "20055")
        assertMicro("Pomme de terre cuite à l'eau", 0.15, 0.0, "4003")
        // Viande / poisson
        assertMicro("Blanc de poulet grillé", 0.72, 0.0, "36018")
        assertMicro("Steak de bœuf grillé", 5.39, 6.0, "6200")
        assertMicro("Saumon grillé", 0.48, 13.5, "26229")
        assertMicro("Cabillaud cuit", 0.5, 121.0, "25997")
        // Œuf
        assertMicro("Œuf entier (cru)", 1.01, 35.3, "22000")
        // Laitage
        assertMicro("Lait demi-écrémé", 0.41, 25.8, "19041")
        assertMicro("Emmental", 3.48, 26.0, "12115")
        assertMicro("Yaourt nature", 0.52, 38.0, "19593")
        // Céréale / légumineuse
        assertMicro("Flocons d'avoine", 2.6, 0.5, "32140")
        assertMicro("Pain blanc (baguette)", 0.73, 0.0, "7001")
        assertMicro("Riz blanc cuit", 0.0, 0.0, "9104")
        assertMicro("Lentilles cuites", 1.25, 0.0, "20360")
        assertMicro("Pois chiches cuits", 1.1, 0.0, "20507")
        // Graines de chia : zinc connu, iode absent de Ciqual (pas inventé)
        assertMicro("Graines de chia", 4.58, null)
    }

    @Test fun referenceIntakeMatchesExistingSexRule() {
        // Fer : sexe inconnu = besoin le plus élevé (femme). Zinc : idem (homme, phytates 600 mg).
        assertEquals(11.0, referenceIntake("iron", true, 2000), 0.0)
        assertEquals(16.0, referenceIntake("iron", false, 2000), 0.0)
        assertEquals(16.0, referenceIntake("iron", null, 2000), 0.0)
        assertEquals(11.7, referenceIntake("zinc", true, 2000), 0.0)
        assertEquals(9.3, referenceIntake("zinc", false, 2000), 0.0)
        assertEquals(11.7, referenceIntake("zinc", null, 2000), 0.0)
        assertEquals(150.0, referenceIntake("iodine", true, 2000), 0.0)
        assertEquals(150.0, referenceIntake("iodine", false, 2000), 0.0)
        assertEquals(150.0, referenceIntake("iodine", null, 2000), 0.0)
        assertEquals(950.0, referenceIntake("calcium", true, 2000), 0.0)
    }

    private fun entry(date: String, grams: Double, food: Food, id: Long = date.hashCode().toLong()) = Entry(
        id = id, date = date, time = "12:00", name = food.name, grams = grams,
        kcalPer100g = food.kcalPer100g.toDouble(), nutr = food.nutrients,
    )

    @Test fun dayTotalAndSevenDayAverageInNutrientTab() {
        val egg = food("Œuf entier (cru)")
        val day1 = entry("2026-11-23", 100.0, egg)   // 1,01 mg Zn, 35,3 µg I
        val day2a = entry("2026-11-24", 100.0, egg, 1)
        val day2b = entry("2026-11-24", 100.0, egg, 2)  // 2,02 mg Zn, 70,6 µg I ce jour-là
        val week = listOf(day1, day2a, day2b)
        assertEquals(1.01, nutrientSum(listOf(day1), "zinc"), 1e-9)
        assertEquals(35.3, nutrientSum(listOf(day1), "iodine"), 1e-9)
        assertEquals(2.02, nutrientSum(listOf(day2a, day2b), "zinc"), 1e-9)
        // moyenne = total / nombre de jours distincts ayant une entrée (2, pas 7)
        assertEquals((1.01 + 2.02) / 2.0, nutrientDailyAverage(week, "zinc")!!, 1e-9)
        assertEquals((35.3 + 70.6) / 2.0, nutrientDailyAverage(week, "iodine")!!, 1e-9)
        assertNull(nutrientDailyAverage(emptyList(), "zinc"))
        // entrée sans zinc : comptée 0 (totaux sous-estimés, comme fer / calcium)
        val incomplete = Entry(3, "2026-11-25", "08:00", "Inconnu", 50.0, 100.0)
        assertEquals(0.0, nutrientSum(listOf(incomplete), "zinc"), 0.0)
        assertEquals((1.01 + 2.02 + 0.0) / 3.0, nutrientDailyAverage(week + incomplete, "zinc")!!, 1e-9)
    }

    @Test fun recipesCarryZincAndIodineIntoJournalAndMyFoods() {
        val lines = RecipeLogic.parse("100 g de flocons d’avoine, 1 banane, 15 g de graines de chia")
        val t = RecipeLogic.totals(lines)
        val oats = food("Flocons d'avoine")
        val banana = lines[1].food!!
        val chia = food("Graines de chia")
        val expectedZn = oats.nutrients["zinc"]!! * 1.0 +
            banana.nutrients["zinc"]!! * (lines[1].grams!! / 100.0) +
            chia.nutrients["zinc"]!! * 0.15
        assertEquals(expectedZn, t.micros["zinc"]!!, 1e-9)
        // chia sans iode Ciqual : somme partielle (avoine + banane seulement)
        assertNull(chia.nutrients["iodine"])
        val expectedI = oats.nutrients["iodine"]!! * 1.0 +
            banana.nutrients["iodine"]!! * (lines[1].grams!! / 100.0)
        assertEquals(expectedI, t.micros["iodine"]!!, 1e-9)

        val c = RecipeLogic.toCustomFood("Porridge chia", "100 g de flocons d’avoine, 1 banane, 15 g de graines de chia", lines, 2.0)!!
        assertEquals(expectedZn / t.grams * 100.0, c.micros["zinc"]!!, 1e-9)
        assertEquals(expectedI / t.grams * 100.0, c.micros["iodine"]!!, 1e-9)
        assertEquals(c.fiber, MyFoodsLogic.toFood(c).nutrients["fiber"])
        assertEquals(c.micros["zinc"], MyFoodsLogic.toFood(c).nutrients["zinc"])

        val e = RecipeLogic.toEntry("Porridge chia", "src", lines, 2.0, 1.0, 7, "2026-11-27", "08:00")!!
        assertEquals(c.micros["zinc"]!!, e.nutr["zinc"]!!, 1e-9)
        assertEquals(c.micros["iodine"]!!, e.nutr["iodine"]!!, 1e-9)
        // une portion = la moitié de la recette (2 portions)
        assertEquals(expectedZn / 2.0, e.nutrient("zinc")!!, 1e-9)
        assertEquals(expectedI / 2.0, e.nutrient("iodine")!!, 1e-9)
    }

    @Test fun oldCustomFoodJsonRemainsCompatible() {
        val json = """[{"n":"Ancien","k":200,"c":20,"p":10,"f":8,"t":1,"fi":5}]"""
        val old = MyFoodsLogic.fromJson(json).single()
        assertEquals("Ancien", old.name)
        assertEquals(5.0, old.fiber!!, 0.0)
        assertTrue(old.micros.isEmpty())
        assertNull(MyFoodsLogic.toFood(old).nutrients["zinc"])

        val with = CustomFood("Ancien zinc", 200.0, 20.0, 10.0, 8.0, 2, 5.0, micros = mapOf("zinc" to 1.2, "iodine" to 40.0))
        val back = MyFoodsLogic.fromJson(MyFoodsLogic.toJson(listOf(with))).single()
        assertEquals(1.2, back.micros["zinc"]!!, 0.0)
        assertEquals(40.0, back.micros["iodine"]!!, 0.0)
        // mise à jour partielle (sans micros) : les oligo-éléments déjà enregistrés sont conservés
        val kept = MyFoodsLogic.upsert(listOf(with), CustomFood("Ancien zinc", 180.0)).single()
        assertEquals(180.0, kept.kcal100!!, 0.0)
        assertEquals(1.2, kept.micros["zinc"]!!, 0.0)
    }

    @Test fun exportCsvAndJsonIncludeZincAndIodine() {
        assertTrue(ExportData.ENTRY_HEADER.contains("Zinc (mg)"))
        assertTrue(ExportData.ENTRY_HEADER.contains("Iode (µg)"))
        val egg = food("Œuf entier (cru)")
        val e = entry("2026-11-27", 100.0, egg)
        val csv = ExportData.entriesCsv(listOf(e))
        assertTrue(csv.contains("Zinc (mg)"))
        assertTrue(csv.contains("Iode (µg)"))
        assertTrue(csv.contains(ExportData.num(1.01)))
        assertTrue(csv.contains(ExportData.num(35.3)))
        val json = ExportData.json(listOf(e), 2000, "2.22", "2026-11-27")
        val root = JSONObject(json)
        val nutr = root.getJSONArray("entrees").getJSONObject(0).getJSONObject("nutriments")
        assertEquals(1.01, nutr.getDouble("zinc"), 0.0)
        assertEquals(35.3, nutr.getDouble("iodine"), 0.0)
        assertEquals("mg", root.getJSONObject("unites_nutriments").getString("zinc"))
        assertEquals("µg", root.getJSONObject("unites_nutriments").getString("iodine"))
    }
}
