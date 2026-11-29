package com.wolnerman.calories

import org.junit.Assert.*
import org.junit.Test

/**
 * v2.22 : légumes racines Ciqual 2025 (valeurs officielles, convention v2.10 : G = glucides disponibles),
 * alias de recherche, non-régression olive/lin/coco et parseur de recettes.
 */
class V222Test {

    private fun food(name: String): Food =
        foodByName(name) ?: error("aliment absent : $name")

    private fun assertCiqual(name: String, code: String, kcal: Int, carbs: Double, proteins: Double, fat: Double, fiber: Double) {
        val f = food(name)
        assertEquals(name, "Ciqual $code", f.source)
        assertEquals("$name kcal", kcal, f.kcalPer100g)
        assertEquals("$name G", carbs, f.carbs!!, 0.05)
        assertEquals("$name P", proteins, f.proteins!!, 0.05)
        assertEquals("$name L", fat, f.fat!!, 0.05)
        assertEquals("$name fibres", fiber, f.nutrients["fiber"]!!, 0.05)
        // convention v2.10 : G de la fiche = glucides disponibles (sans fibres)
        val form = FoodFormLogic.fill(FoodForm(), f)
        val total = KcalLogic.totalCarbs(f.carbs, f.nutrients["fiber"])!!
        val shown = (form.carbs100.toDoubleOrNull() ?: form.carbs100.replace(',', '.').toDouble())
        assertEquals("$name G affiché", total, shown, 0.05)
        assertEquals(name, findFood(name)?.name)
    }

    @Test fun requestedRootVegetablesArePresentWithOfficialValues() {
        assertCiqual("Carotte crue", "20009", 30, 5.2, 0.8, 0.0, 2.9)
        assertCiqual("Betterave rouge crue", "20091", 40, 6.3, 1.6, 0.2, 2.8)
        assertCiqual("Betterave rouge cuite", "20003", 42, 7.1, 1.4, 0.4, 2.5)
        assertCiqual("Radis rouge cru", "20045", 11, 1.5, 0.9, 0.0, 1.4)
        assertCiqual("Navet cru", "20064", 26, 4.4, 0.9, 0.1, 1.8)
        assertCiqual("Panais cru", "20181", 68, 12.6, 1.2, 0.3, 4.9)
        assertCiqual("Panais cuit", "20325", 91, 16.6, 1.9, 0.5, 5.6)
        assertCiqual("Céleri-rave cru", "20055", 26, 4.0, 1.4, 0.0, 4.5)
        assertCiqual("Pomme de terre cuite à l'eau", "4003", 81, 16.8, 1.8, 0.3, 1.8)
        // ancien nom / alias toujours reconnu
        assertEquals("Pomme de terre cuite à l'eau", foodByName("Pomme de terre cuite")?.name)
    }

    @Test fun usefulCookedAndBlackRadishVariants() {
        assertCiqual("Carotte cuite", "20306", 30, 5.7, 0.2, 0.0, 3.3)
        assertCiqual("Navet cuit", "20321", 18, 3.2, 0.8, 0.0, 2.1)
        assertCiqual("Céleri-rave cuit", "20025", 36, 4.6, 1.3, 0.9, 2.6)
        assertCiqual("Radis noir cru", "20089", 28, 5.5, 0.9, 0.0, 1.2)
    }

    @Test fun writingVariantsFindTheRightFood() {
        assertEquals("Carotte crue", findFood("carotte")?.name)
        assertEquals("Carotte crue", findFood("carottes")?.name)
        assertEquals("Carotte crue", findFood("carote")?.name)
        assertEquals("Carotte cuite", findFood("carotte cuite")?.name)
        assertEquals("Betterave rouge crue", findFood("betterave")?.name)
        assertEquals("Betterave rouge crue", findFood("betteraves")?.name)
        assertEquals("Betterave rouge cuite", findFood("betterave cuite")?.name)
        assertEquals("Radis rouge cru", findFood("radis")?.name)
        assertEquals("Radis rouge cru", findFood("radis rouge")?.name)
        assertEquals("Radis noir cru", findFood("radis noir")?.name)
        assertEquals("Navet cru", findFood("navet")?.name)
        assertEquals("Navet cuit", findFood("navet cuit")?.name)
        assertEquals("Panais cru", findFood("panais")?.name)
        assertEquals("Panais cuit", findFood("panais cuit")?.name)
        assertEquals("Céleri-rave cru", findFood("céleri-rave")?.name)
        assertEquals("Céleri-rave cru", findFood("celeri rave")?.name)
        assertEquals("Céleri-rave cru", findFood("celeri-rave")?.name)
        assertEquals("Céleri-rave cuit", findFood("celeri rave cuit")?.name)
        assertEquals("Céleri branche", findFood("céleri")?.name)
        assertEquals("Céleri branche", findFood("celeri")?.name)
        assertEquals("Pomme de terre cuite à l'eau", findFood("pomme de terre")?.name)
        assertEquals("Pomme de terre cuite à l'eau", findFood("pommes de terre")?.name)
        assertEquals("Pomme de terre cuite à l'eau", findFood("patate")?.name)
        assertEquals("Pomme de terre cuite à l'eau", findFood("pdt")?.name)
        assertTrue(findFood("patate douce")?.name!!.startsWith("Patate douce"))
    }

    @Test fun noDuplicateRootNames() {
        val names = listOf(
            "Carotte crue", "Betterave rouge crue", "Betterave rouge cuite", "Radis rouge cru",
            "Navet cru", "Panais cru", "Panais cuit", "Céleri-rave cru", "Pomme de terre cuite à l'eau",
        )
        names.forEach { n -> assertEquals(1, BUILTIN_FOODS.count { it.name == n }) }
        assertEquals(569, BUILTIN_FOODS.size)
        assertTrue(BUILTIN_FOODS.none { it.name == "Radis" }) // ancien libellé remplacé, alias « radis » conservé
    }

    @Test fun recipeParserFindsRoots() {
        val lines = RecipeLogic.parse("100 g de carottes, 1 panais, 50 g de betterave")
        assertEquals(3, lines.size)
        assertEquals("Carotte crue", lines[0].food?.name)
        assertEquals(100.0, lines[0].grams!!, 0.0)
        assertEquals("Panais cru", lines[1].food?.name)
        assertEquals(150.0, lines[1].grams!!, 0.0)
        assertEquals("Betterave rouge crue", lines[2].food?.name)
        assertEquals(50.0, lines[2].grams!!, 0.0)
        val t = RecipeLogic.totals(lines)
        assertEquals(3, t.included)
        assertTrue(t.kcal > 0)
        // l'exemple avoine-banane-chia de v2.20 reste juste
        val ex = RecipeLogic.parse("100 g de flocons d’avoine, 1 banane, 15 g de graines de chia…")
        assertEquals(listOf("Flocons d'avoine", "Banane", "Graines de chia"), ex.map { it.food?.name })
        assertEquals(235.0, RecipeLogic.totals(ex).grams, 0.0)
        assertEquals(499, RecipeLogic.kcalDisplay(RecipeLogic.totals(ex).kcal))
    }

    @Test fun searchRegressionsUnchanged() {
        assertEquals("Olives", findFood("olive")?.name)
        assertEquals("Graines de lin", findFood("lin")?.name)
        assertEquals("Noix de coco (chair fraîche)", findFood("coco")?.name)
        assertEquals("Noix (cerneaux)", findFood("noix")?.name)
        assertEquals("Graines de tournesol", findFood("tournesol")?.name)
        assertEquals("Gingembre frais", findFood("gingembre")?.name)
        assertEquals("Poulet curry coco", findFood("curry")?.name)
        assertEquals("Piment (cru)", findFood("piment")?.name)
        assertEquals("Colombo de poulet", findFood("colombo")?.name)
        assertEquals("Huile d'olive", findFood("huile d'olive")?.name)
        assertEquals("Huile de lin", findFood("huile de lin")?.name)
        assertEquals("Huile de coco", findFood("huile coco")?.name)
    }
}
