package com.happen.app.data

import android.content.Context
import androidx.room.*
import com.happen.app.domain.Amounts
import com.happen.app.domain.StatedAmount
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class Source { BLS, OPEN_FOOD_FACTS, OWN }
enum class MealSlot { BREAKFAST, LUNCH, DINNER, SNACKS }
/** What a Dose of a Supplement is counted in. */
enum class DoseUnit { CAPSULE, TABLET, DROP, ML, GRAM, SCOOP, SACHET, PIECE }
enum class EntryKind { FOOD, SAVED_MEAL, QUICK_ADD, ESTIMATE }

/** Amounts are per 100 g, or per 100 ml when [liquid]. [searchNames] are the Search Names, separated by commas. */
@Entity(tableName = "food", indices = [Index("source", "externalId", unique = true)])
@Serializable
data class Food(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: Source,
    val externalId: String?,
    val nameDe: String,
    val nameEn: String,
    val brand: String? = null,
    @Serializable(AmountsSerializer::class) val per100: Amounts,
    val liquid: Boolean = false,
    val packServing: Float? = null,
    val lastAmount: Float? = null,
    val lastUsedAt: Long? = null,
    /** Blank for Foods without a Romanian name. */
    @ColumnInfo(defaultValue = "") val nameRo: String = "",
    @ColumnInfo(defaultValue = "") val searchNames: String = "",
)

@Entity(
    tableName = "portion",
    foreignKeys = [ForeignKey(Food::class, ["id"], ["foodId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("foodId")],
)
@Serializable
data class Portion(@PrimaryKey(autoGenerate = true) val id: Long = 0, val foodId: Long, val label: String, val amount: Float)

/** Names and amounts are copied in, so later changes to a Food or Saved Meal never alter the diary. */
@Entity(tableName = "entry", indices = [Index("day")])
@Serializable
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val day: Long,
    val minuteOfDay: Int,
    val slot: MealSlot,
    val kind: EntryKind,
    val nameDe: String,
    val nameEn: String,
    val foodId: Long? = null,
    val mealId: Long? = null,
    val amount: Float? = null,
    val unit: String? = null,
    @Serializable(AmountsSerializer::class) val nutrients: Amounts,
    @ColumnInfo(defaultValue = "") val nameRo: String = "",
)

@Entity(tableName = "saved_meal")
@Serializable
data class SavedMeal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val servings: Float = 1f,
    val cookedWeight: Float? = null,
    val lastUsedAt: Long? = null,
)

@Entity(
    tableName = "saved_meal_item",
    foreignKeys = [
        ForeignKey(SavedMeal::class, ["id"], ["mealId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Food::class, ["id"], ["foodId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("mealId"), Index("foodId")],
)
@Serializable
data class SavedMealItem(@PrimaryKey(autoGenerate = true) val id: Long = 0, val mealId: Long, val foodId: Long, val amount: Float)

data class BlsCode(val id: Long, val externalId: String)

data class ItemWithFood(@Embedded val item: SavedMealItem, @Relation(parentColumn = "foodId", entityColumn = "id") val food: Food)

data class MealWithItems(
    @Embedded val meal: SavedMeal,
    @Relation(entity = SavedMealItem::class, parentColumn = "id", entityColumn = "mealId") val items: List<ItemWithFood>,
)

@Entity(tableName = "weight")
@Serializable
data class Weight(@PrimaryKey val day: Long, val kg: Float)

/** The energy Target in force from [fromDay] until the next row. */
@Entity(tableName = "target")
@Serializable
data class Target(@PrimaryKey val fromDay: Long, val kcal: Int)

/** The label states [amounts] for [per] units, and one Dose is [dose] units. */
@Entity(tableName = "supplement")
@Serializable
data class Supplement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val unit: DoseUnit = DoseUnit.CAPSULE,
    val dose: Float = 1f,
    val per: Float = 1f,
    val amounts: List<StatedAmount>,
    /** One bit per weekday from Monday on. 0 means when needed. */
    val weekdays: Int = EVERY_DAY,
) {
    /** Epoch day 0 was a Thursday. */
    fun isDue(day: Long) = weekdays shr Math.floorMod(day + 3, 7) and 1 == 1

    companion object { const val EVERY_DAY = 0b1111111 }
}

/** Name and amounts are copied in, so later changes to the Supplement never alter the diary. */
@Entity(tableName = "supplement_entry", indices = [Index("day")])
@Serializable
data class SupplementEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val day: Long,
    val minuteOfDay: Int,
    val supplementId: Long?,
    val name: String,
    val unit: DoseUnit,
    /** Units taken. [amounts] and [nutrients] are for all of them together. */
    val dose: Float,
    val amounts: List<StatedAmount>,
    @Serializable(AmountsSerializer::class) val nutrients: Amounts,
)

/** The answer to whether everything was logged. A Day marked as not [complete] is an Incomplete Day. */
@Entity(tableName = "day_mark")
@Serializable
data class DayMark(@PrimaryKey val day: Long, val complete: Boolean)

class Converters {
    @TypeConverter fun toText(a: List<StatedAmount>): String = Json.encodeToString(a)
    @TypeConverter fun toStated(text: String): List<StatedAmount> = lenientJson.decodeFromString(text)
    @TypeConverter fun toBytes(a: Amounts): ByteArray = a.toBytes()
    @TypeConverter fun toAmounts(b: ByteArray): Amounts = Amounts.fromBytes(b)
}

@Dao
interface HappenDao {
    @Query("SELECT * FROM entry WHERE day = :day ORDER BY minuteOfDay, id") fun entries(day: Long): Flow<List<Entry>>
    @Query("SELECT * FROM entry WHERE day BETWEEN :from AND :to") fun entriesBetween(from: Long, to: Long): Flow<List<Entry>>
    @Query("SELECT * FROM entry WHERE id = :id") suspend fun entry(id: Long): Entry?
    @Upsert suspend fun save(entry: Entry): Long
    @Insert suspend fun insertEntries(entries: List<Entry>)
    @Delete suspend fun delete(entry: Entry)

    @Query("SELECT * FROM food WHERE id = :id") fun food(id: Long): Flow<Food?>
    @Query("SELECT * FROM food WHERE source = :source AND externalId = :externalId") suspend fun find(source: Source, externalId: String): Food?
    @Query("SELECT * FROM food WHERE source = 'BLS' AND externalId IN (:codes)") suspend fun keptBlsFoods(codes: List<String>): List<Food>
    @Query("SELECT * FROM food WHERE source != 'BLS' OR searchNames != ''") suspend fun searchableFoods(): List<Food>
    @Query("SELECT * FROM food WHERE lastUsedAt IS NOT NULL ORDER BY lastUsedAt DESC LIMIT 30") fun recentFoods(): Flow<List<Food>>
    /** Foods logged on at least three Days for this Meal Slot since [from], the most usual first. */
    @Query(
        "SELECT food.* FROM food JOIN (SELECT foodId, COUNT(DISTINCT day) AS days, MAX(day) AS latest FROM entry WHERE slot = :slot AND day >= :from AND foodId IS NOT NULL " +
            "GROUP BY foodId HAVING days >= 3) AS usual ON usual.foodId = food.id ORDER BY usual.days DESC, usual.latest DESC LIMIT 5",
    ) fun usualFoods(slot: MealSlot, from: Long): Flow<List<Food>>
    @Query("SELECT id, externalId FROM food WHERE source = 'BLS' AND nameRo = ''") suspend fun withoutRomanianName(): List<BlsCode>
    @Query("UPDATE food SET nameRo = :name WHERE id = :id") suspend fun setRomanianName(id: Long, name: String)
    @Query("UPDATE food SET searchNames = :names WHERE id = :id") suspend fun setSearchNames(id: Long, names: String)
    @Insert suspend fun insert(food: Food): Long
    @Update suspend fun update(food: Food)
    @Delete suspend fun delete(food: Food)
    @Query("SELECT COUNT(*) FROM saved_meal_item WHERE foodId = :foodId") suspend fun mealsUsing(foodId: Long): Int
    @Query("UPDATE food SET lastAmount = :amount, lastUsedAt = :at WHERE id = :id") suspend fun markUsed(id: Long, amount: Float, at: Long)

    @Query("SELECT * FROM portion WHERE foodId = :foodId ORDER BY id") fun portions(foodId: Long): Flow<List<Portion>>
    @Insert suspend fun insert(portion: Portion)
    @Delete suspend fun delete(portion: Portion)

    @Transaction @Query("SELECT * FROM saved_meal ORDER BY lastUsedAt DESC, name") fun meals(): Flow<List<MealWithItems>>
    @Transaction @Query("SELECT * FROM saved_meal WHERE id = :id") suspend fun meal(id: Long): MealWithItems?
    @Upsert suspend fun save(meal: SavedMeal): Long
    @Delete suspend fun delete(meal: SavedMeal)
    @Insert suspend fun insertItems(items: List<SavedMealItem>)
    @Query("DELETE FROM saved_meal_item WHERE mealId = :mealId") suspend fun deleteItems(mealId: Long)
    @Query("UPDATE saved_meal SET lastUsedAt = :at WHERE id = :id") suspend fun markMealUsed(id: Long, at: Long)

    @Query("SELECT * FROM supplement ORDER BY name COLLATE NOCASE") fun supplements(): Flow<List<Supplement>>
    @Upsert suspend fun save(supplement: Supplement): Long
    @Delete suspend fun delete(supplement: Supplement)
    @Query("SELECT * FROM supplement_entry WHERE day BETWEEN :from AND :to ORDER BY day, minuteOfDay, id") fun supplementEntries(from: Long, to: Long): Flow<List<SupplementEntry>>
    @Upsert suspend fun save(entry: SupplementEntry): Long
    @Delete suspend fun delete(entry: SupplementEntry)

    @Query("SELECT * FROM day_mark") fun dayMarks(): Flow<List<DayMark>>
    @Upsert suspend fun save(mark: DayMark)
    @Query("SELECT MAX(day) FROM entry WHERE day BETWEEN :from AND :to") fun lastLoggedDay(from: Long, to: Long): Flow<Long?>

    @Query("SELECT * FROM weight ORDER BY day") fun weights(): Flow<List<Weight>>
    @Upsert suspend fun save(weight: Weight)
    @Delete suspend fun delete(weight: Weight)

    @Query("SELECT * FROM target WHERE fromDay <= :day ORDER BY fromDay DESC LIMIT 1") fun target(day: Long): Flow<Target?>
    @Upsert suspend fun save(target: Target)

    @Query("SELECT * FROM food") suspend fun allFoods(): List<Food>
    @Query("SELECT * FROM portion") suspend fun allPortions(): List<Portion>
    @Query("SELECT * FROM entry ORDER BY day, minuteOfDay, id") suspend fun allEntries(): List<Entry>
    @Query("SELECT * FROM saved_meal") suspend fun allMeals(): List<SavedMeal>
    @Query("SELECT * FROM saved_meal_item") suspend fun allItems(): List<SavedMealItem>
    @Query("SELECT * FROM weight") suspend fun allWeights(): List<Weight>
    @Query("SELECT * FROM target") suspend fun allTargets(): List<Target>
    @Query("SELECT * FROM supplement") suspend fun allSupplements(): List<Supplement>
    @Query("SELECT * FROM supplement_entry ORDER BY day, minuteOfDay, id") suspend fun allSupplementEntries(): List<SupplementEntry>
    @Query("SELECT * FROM day_mark") suspend fun allDayMarks(): List<DayMark>
    @Insert suspend fun insertSupplements(all: List<Supplement>)
    @Insert suspend fun insertSupplementEntries(all: List<SupplementEntry>)
    @Insert suspend fun insertDayMarks(all: List<DayMark>)
    @Query("DELETE FROM supplement") suspend fun clearSupplements()
    @Query("DELETE FROM supplement_entry") suspend fun clearSupplementEntries()
    @Query("DELETE FROM day_mark") suspend fun clearDayMarks()
    @Insert suspend fun insertFoods(all: List<Food>)
    @Insert suspend fun insertPortions(all: List<Portion>)
    @Insert suspend fun insertMeals(all: List<SavedMeal>)
    @Insert suspend fun insertWeights(all: List<Weight>)
    @Insert suspend fun insertTargets(all: List<Target>)
    @Query("DELETE FROM entry") suspend fun clearEntries()
    @Query("DELETE FROM saved_meal") suspend fun clearMeals()
    @Query("DELETE FROM food") suspend fun clearFoods()
    @Query("DELETE FROM weight") suspend fun clearWeights()
    @Query("DELETE FROM target") suspend fun clearTargets()
}

@Database(
    entities = [Food::class, Portion::class, Entry::class, SavedMeal::class, SavedMealItem::class, Weight::class, Target::class, Supplement::class, SupplementEntry::class, DayMark::class],
    version = 2,
    autoMigrations = [AutoMigration(1, 2)], // only adds tables and columns
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class HappenDatabase : RoomDatabase() {
    abstract fun dao(): HappenDao

    companion object {
        fun open(context: Context, name: String = "happen.db") = Room.databaseBuilder(context, HappenDatabase::class.java, name).build()
    }
}
