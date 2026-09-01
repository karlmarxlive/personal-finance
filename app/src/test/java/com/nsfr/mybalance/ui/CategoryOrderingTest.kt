package com.nsfr.mybalance.ui

import com.nsfr.mybalance.data.CategoryEntity
import com.nsfr.mybalance.data.CategoryType
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryOrderingTest {
    @Test
    fun `frequent categories come first and ties keep original order`() {
        val first = category(1, "Первая")
        val second = category(2, "Вторая")
        val third = category(3, "Третья")

        val result = categoriesByUsage(
            categories = listOf(first, second, third),
            categoryUsage = mapOf(first.id to 2, second.id to 5, third.id to 2),
            type = CategoryType.EXPENSE,
        )

        assertEquals(listOf(second, first, third), result)
    }

    private fun category(id: Long, name: String) = CategoryEntity(
        id = id,
        name = name,
        type = CategoryType.EXPENSE,
        iconKey = "other",
        colorArgb = 0xFFFFC107,
    )
}
