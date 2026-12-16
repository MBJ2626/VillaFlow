package tn.villaflow.app.data

import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AppException
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.CategoryRepository

class SupabaseCategoryRepository(private val postgrest: Postgrest) : CategoryRepository {
    override suspend fun categories(villaId: String): List<Category> = serverCall {
        postgrest
            .from("categories")
            .select(Columns.list("id", "name", "icon", "sort_order", "is_active")) {
                filter { eq("property_id", villaId) }
                order("sort_order", Order.ASCENDING)
                order("name", Order.ASCENDING)
            }.decodeList<CategoryRow>()
            .map { it.toDomain() }
    }

    override suspend fun add(villaId: String, category: Category) = serverCall {
        val row =
            buildJsonObject {
                put("id", category.id)
                put("property_id", villaId)
                put("name", category.name)
                put("icon", category.icon)
                put("sort_order", category.sortOrder)
            }
        try {
            postgrest.from("categories").upsert(row) { ignoreDuplicates = true }
        } catch (e: RestException) {
            // The only policy on this insert is the owner's setting.
            if (e.statusCode ==
                HttpStatusCode.Forbidden.value
            ) {
                throw AppException(AppError.CATEGORIES_READ_ONLY, e)
            }
            throw e
        }
        Unit
    }

    override suspend fun update(category: Category) = serverCall {
        val updated =
            postgrest
                .from("categories")
                .update(
                    buildJsonObject {
                        put("name", category.name)
                        put("icon", category.icon)
                        put("sort_order", category.sortOrder)
                        put("is_active", category.isActive)
                    }
                ) {
                    select(Columns.list("id"))
                    filter { eq("id", category.id) }
                }.decodeList<IdRow>()
        // Row level security hides the row instead of failing.
        if (updated.isEmpty()) throw AppException(AppError.CATEGORIES_READ_ONLY)
    }
}
