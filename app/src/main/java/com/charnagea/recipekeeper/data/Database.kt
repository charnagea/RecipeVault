package com.charnagea.recipekeeper.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.charnagea.recipekeeper.core.Line
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

@Entity(tableName = "recipes")
data class RecipeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val originalTitle: String,
    val sourceUrl: String,
    val language: String,       // language the page was in, e.g. "ro" or "en"
    val ingredients: String,    // JSON list of lines
    val steps: String,          // JSON list of lines
    val createdAt: Long,
)

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipes ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<RecipeEntity>>

    @Query("SELECT * FROM recipes WHERE id = :id")
    fun observe(id: Long): Flow<RecipeEntity?>

    @Query("SELECT id FROM recipes WHERE sourceUrl = :url LIMIT 1")
    suspend fun findIdByUrl(url: String): Long?

    @Insert
    suspend fun insert(recipe: RecipeEntity): Long

    @Query("DELETE FROM recipes WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [RecipeEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "recipes.db")
                .build()
                .also { instance = it }
        }
    }
}

object LineCodec {
    fun encode(lines: List<Line>): String = buildJsonArray {
        lines.forEach { l ->
            addJsonObject {
                put("t", l.text)
                put("o", l.original)
                put("h", l.isHeader)
            }
        }
    }.toString()

    fun decode(s: String): List<Line> = runCatching {
        Json.parseToJsonElement(s).jsonArray.map { e ->
            val o = e.jsonObject
            Line(
                text = o["t"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                original = o["o"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                isHeader = o["h"]?.jsonPrimitive?.booleanOrNull ?: false,
            )
        }
    }.getOrDefault(emptyList())
}
