package com.wolnerman.calories

import org.junit.Assert.*
import org.junit.Test

/**
 * v2.23 : Bavaria 8.6 Original, d'après Ciqual 5002 « Bière forte (>8° alcool) »,
 * alcool ajusté à 8,6 % vol (6,79 g/100 ml). Micronutriments identiques à la fiche Ciqual.
 */
class V223Test {

    private val L = FoodFormLogic
    private fun food(name: String) = foodByName(name) ?: error("aliment absent : $name")
    private fun eff(f: FoodForm) = KcalLogic.effective(f.kcal100, f.carbs100, f.prot100, f.fat100, f.fiber100, f.alcohol100)

    @Test fun foodCountIncludesBavaria() {
        assertEquals(569, BUILTIN_FOODS.size)
        assertEquals(1, BUILTIN_FOODS.count { it.name == "Bavaria 8.6 Original" })
    }

    @Test fun officialAdjustedValuesPer100ml() {
        val f = food("Bavaria 8.6 Original")
        val base = food("Bière forte")
        assertEquals("Ciqual 5002 (alcool ajusté à 8,6 % vol)", f.source)
        assertEquals("Ciqual 5002", base.source)
        assertEquals(68, f.kcalPer100g)
        assertEquals(4.6, f.carbs!!, 0.0)
        assertEquals(0.5, f.proteins!!, 0.0)
        assertEquals(0.0, f.fat!!, 0.0)
        assertEquals(6.79, f.alcohol!!, 0.0)
        assertEquals(500.0, f.unitGrams!!, 0.0)
        assertEquals("canette", f.unitLabel)
        // micronutriments = exactement ceux de la bière forte Ciqual 5002 (aucun inventé)
        for (k in listOf("fiber", "sugars", "salt", "satfat", "calcium", "iron", "vitc", "vitd", "zinc", "iodine")) {
            assertEquals("nutriment $k", base.nutrients[k], f.nutrients[k])
        }
        assertEquals(0.0, f.nutrients["fiber"]!!, 0.0)
        assertEquals(0.02, f.nutrients["salt"]!!, 0.0)
        assertEquals(0.0, f.nutrients["satfat"]!!, 0.0)
        assertEquals(4.0, f.nutrients["calcium"]!!, 0.0)
        assertEquals(0.02, f.nutrients["iron"]!!, 0.0)
        assertEquals(0.0, f.nutrients["vitc"]!!, 0.0)
        assertEquals(0.0, f.nutrients["vitd"]!!, 0.0)
        assertEquals(0.01, f.nutrients["zinc"]!!, 0.0)
        assertEquals(1.8, f.nutrients["iodine"]!!, 0.0)
        assertNull(f.nutrients["sugars"])
    }

    @Test fun kcalWithAlcoholFor100mlAnd500mlCan() {
        val f = food("Bavaria 8.6 Original")
        // 4,6×4 + 0,5×4 + 0×9 + 6,79×7 = 20,4 + 47,53 = 67,93 → 67,9 kcal/100 ml
        val per100 = KcalLogic.fromMacros(f.carbs, f.proteins, f.fat, f.nutrients["fiber"], f.alcohol)!!
        assertEquals(67.9, per100, 0.05)
        assertEquals(67.9, KcalLogic.forFood(f)!!, 0.05)
        // sans alcool on n'aurait que ~20 kcal : le formulaire ne doit pas les écraser
        val withoutAlcohol = KcalLogic.fromMacros(f.carbs, f.proteins, f.fat, f.nutrients["fiber"], null)!!
        assertEquals(20.4, withoutAlcohol, 0.05)
        val form = L.pick(FoodForm(), f)
        assertEquals(6.79, form.alcohol100!!, 0.0)
        val r = eff(form)
        assertTrue(r.computed)
        assertEquals(67.9, r.kcal100!!, 0.05)
        assertTrue(KcalLogic.formula(r).contains("alcool"))
        val oneCan = calculate(500.0, r.kcal100, f.carbs, f.proteins, f.fat)!!
        assertEquals(340, oneCan.kcal) // 67,9 × 5 = 339,5 → 340 kcal
        assertEquals(23.0, oneCan.carbs!!, 0.05)     // 4,6 × 5
        assertEquals(2.5, oneCan.proteins!!, 0.05)   // 0,5 × 5
        assertEquals(0.0, oneCan.fat!!, 0.0)
        val per100g = calculate(100.0, r.kcal100)!!
        assertEquals(68, per100g.kcal) // 67,9 arrondi
    }

    @Test fun writingVariantsFindTheBeer() {
        val expected = "Bavaria 8.6 Original"
        val queries = listOf(
            "Bavaria 8.6 Original",
            "Bavaria 8.6",
            "bavaria",
            "Bavaria",
            "bière 8,6 %",
            "biere 8.6",
            "8.6 Original",
            "8,6 original",
            "8.6",
            "8,6",
            "bière forte 8.6",
            "Intense Blond Beer",
            "Bavaria 8.6 Original (Intense Blond Beer)",
        )
        queries.forEach { q ->
            assertEquals("findFood($q)", expected, findFood(q)?.name)
        }
        // foodByName : nom exact et alias exacts (pliés)
        assertEquals(expected, foodByName("Bavaria 8.6 Original")?.name)
        assertEquals(expected, foodByName("Bavaria 8.6")?.name)
        assertEquals(expected, foodByName("bavaria")?.name)
        assertEquals(expected, foodByName("8.6")?.name)
        assertEquals(expected, foodByName("8,6")?.name)
        assertEquals(expected, foodByName("bière 8,6 %")?.name)
        assertEquals(expected, foodByName("biere 8.6")?.name)
        assertEquals(expected, foodByName("8.6 Original")?.name)
    }

    @Test fun recipeParserFindsCanAnd500ml() {
        val a = RecipeLogic.parse("1 canette de bavaria 8.6").single()
        assertEquals("Bavaria 8.6 Original", a.food?.name)
        assertEquals(500.0, a.grams!!, 0.0)
        val b = RecipeLogic.parse("500 ml de bière 8.6").single()
        assertEquals("Bavaria 8.6 Original", b.food?.name)
        assertEquals(500.0, b.grams!!, 0.0)
        val t = RecipeLogic.totals(listOf(a))
        assertEquals(500.0, t.grams, 0.0)
        assertEquals(339.5, t.kcal, 0.05) // 67,9 kcal/100 ml × 5
        assertEquals(23.0, t.carbs!!, 0.05)
        assertEquals(2.5, t.proteins!!, 0.05)
        assertEquals(0.0, t.fat!!, 0.05)
        val entry = RecipeLogic.toEntry("Bavaria", "1 canette de bavaria 8.6", listOf(a), 1.0, 1.0, 1, "2026-11-29", "19:00")!!
        assertEquals(340, entry.kcal)
    }

    @Test fun existingBeersAndSearchesUnchanged() {
        assertEquals("Bière", findFood("bière")?.name)
        assertEquals("Bière", findFood("biere")?.name)
        assertEquals("Bière forte", findFood("bière forte")?.name)
        assertEquals("Bière sans alcool", findFood("bière sans alcool")?.name)
        val regular = food("Bière")
        assertEquals("Ciqual 5001", regular.source)
        assertEquals(330.0, regular.unitGrams!!, 0.0)
        assertEquals(3.6, regular.alcohol!!, 0.0)
        val can = quantityFor(parseQuantity("1 canette de bière"), regular)!!
        assertEquals(330.0, can.grams, 0.0)
        val strong = food("Bière forte")
        assertEquals(6.0, strong.alcohol!!, 0.0)
        assertEquals(62, strong.kcalPer100g)
        assertEquals(330.0, quantityFor(parseQuantity("1 canette de bière forte"), strong)!!.grams, 0.0)
    }

}
