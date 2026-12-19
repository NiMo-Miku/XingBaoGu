package com.xingbaogu.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.xingbaogu.core.database.entity.CategoryAccountHabitEntity
import com.xingbaogu.core.database.entity.ChildCategoryEntity
import com.xingbaogu.core.database.entity.ParentCategoryEntity

@Dao
internal abstract class CategoryDao {
    @Insert
    abstract suspend fun insertParent(parent: ParentCategoryEntity): Long

    @Update
    protected abstract suspend fun updateParentRow(parent: ParentCategoryEntity): Int

    @Query("UPDATE child_category SET type = :type, updateTime = :updatedAt WHERE parentId = :id AND type != :type")
    protected abstract suspend fun alignChildTypes(id: Long, type: Int, updatedAt: Long)

    @Transaction
    open suspend fun updateParent(parent: ParentCategoryEntity): Int {
        val changed = updateParentRow(parent)
        if (changed != 0) alignChildTypes(parent.id, parent.type, parent.updateTime)
        return changed
    }

    @Query("DELETE FROM parent_category WHERE id = :id")
    abstract suspend fun deleteParent(id: Long): Int

    @Query("SELECT * FROM parent_category WHERE id = :id")
    abstract suspend fun getParent(id: Long): ParentCategoryEntity?

    @Query("""
        SELECT * FROM parent_category WHERE (:type IS NULL OR type = :type) AND (:includeHidden OR hide = 0)
        ORDER BY positionWeight, id
    """)
    abstract suspend fun listParents(type: Int? = null, includeHidden: Boolean = false): List<ParentCategoryEntity>

    @Insert
    protected abstract suspend fun insertChildRow(child: ChildCategoryEntity): Long

    @Update
    protected abstract suspend fun updateChildRow(child: ChildCategoryEntity): Int

    @Transaction
    open suspend fun insertChild(child: ChildCategoryEntity): Long {
        requireMatchingParent(child)
        return insertChildRow(child)
    }

    @Transaction
    open suspend fun updateChild(child: ChildCategoryEntity): Int {
        requireMatchingParent(child)
        return updateChildRow(child)
    }

    @Query("DELETE FROM child_category WHERE id = :id")
    abstract suspend fun deleteChild(id: Long): Int

    @Query("SELECT * FROM child_category WHERE id = :id")
    abstract suspend fun getChild(id: Long): ChildCategoryEntity?

    @Query("""
        SELECT c.* FROM child_category AS c JOIN parent_category AS p ON p.id = c.parentId
        WHERE (:parentId IS NULL OR c.parentId = :parentId) AND (:type IS NULL OR c.type = :type)
            AND (:includeHidden OR (c.hide = 0 AND p.hide = 0))
        ORDER BY c.positionWeight, c.id
    """)
    abstract suspend fun listChildren(
        parentId: Long? = null,
        type: Int? = null,
        includeHidden: Boolean = false,
    ): List<ChildCategoryEntity>

    private suspend fun requireMatchingParent(child: ChildCategoryEntity) {
        require(getParent(child.parentId)?.type == child.type) { "Child category must match its parent's type" }
    }
    @Query("""
        SELECT EXISTS(SELECT 1 FROM bill WHERE parentCategoryId = :id OR childCategoryId IN (
            SELECT id FROM child_category WHERE parentId = :id
        )) OR EXISTS(SELECT 1 FROM cycle WHERE parentCategoryId = :id OR childCategoryId IN (
            SELECT id FROM child_category WHERE parentId = :id
        )) OR EXISTS(SELECT 1 FROM subscription WHERE categoryId IN (
            SELECT id FROM child_category WHERE parentId = :id
        )) OR EXISTS(SELECT 1 FROM budget WHERE categoryId = :id)
    """)
    abstract suspend fun parentHasReferences(id: Long): Boolean

    // 分类批量迁移：来源为父类时连同其全部子类名下的记录一起改挂。
    @Query("""
        UPDATE bill SET parentCategoryId = :toParentId, childCategoryId = :toChildId
        WHERE (:fromChildId IS NOT NULL AND childCategoryId = :fromChildId)
            OR (:fromChildId IS NULL AND (childCategoryId IS NULL AND parentCategoryId = :fromParentId
                OR childCategoryId IN (SELECT id FROM child_category WHERE parentId = :fromParentId)))
    """)
    abstract suspend fun moveBillsToCategory(fromParentId: Long, fromChildId: Long?, toParentId: Long, toChildId: Long?)

    @Query("""
        UPDATE cycle SET parentCategoryId = :toParentId, childCategoryId = :toChildId
        WHERE (:fromChildId IS NOT NULL AND childCategoryId = :fromChildId)
            OR (:fromChildId IS NULL AND (childCategoryId IS NULL AND parentCategoryId = :fromParentId
                OR childCategoryId IN (SELECT id FROM child_category WHERE parentId = :fromParentId)))
    """)
    abstract suspend fun moveCyclesToCategory(fromParentId: Long, fromChildId: Long?, toParentId: Long, toChildId: Long)

    @Query("UPDATE subscription SET categoryId = :toChildId WHERE categoryId IN (:fromChildIds)")
    abstract suspend fun moveSubscriptions(fromChildIds: List<Long>, toChildId: Long)

    @Query("UPDATE budget SET categoryId = :toParentId WHERE categoryId = :fromParentId")
    abstract suspend fun moveBudgets(fromParentId: Long, toParentId: Long)

    @Query("""
        SELECT EXISTS(SELECT 1 FROM cycle WHERE childCategoryId IN (:childIds))
            OR EXISTS(SELECT 1 FROM subscription WHERE categoryId IN (:childIds))
            OR EXISTS(SELECT 1 FROM category_account_habit WHERE categoryId IN (:childIds))
    """)
    abstract suspend fun hasChildOnlyReferences(childIds: List<Long>): Boolean

    @Query("SELECT * FROM category_account_habit WHERE categoryId IN (:childIds)")
    abstract suspend fun habitsForCategories(childIds: List<Long>): List<CategoryAccountHabitEntity>

    @Upsert
    abstract suspend fun upsertHabits(habits: List<CategoryAccountHabitEntity>)

    @Query("DELETE FROM category_account_habit WHERE categoryId IN (:childIds) AND categoryId != :targetId")
    abstract suspend fun deleteMigratedHabits(childIds: List<Long>, targetId: Long)

    @Query("""
        SELECT EXISTS(SELECT 1 FROM bill WHERE childCategoryId = :id)
            OR EXISTS(SELECT 1 FROM cycle WHERE childCategoryId = :id)
            OR EXISTS(SELECT 1 FROM subscription WHERE categoryId = :id)
    """)
    abstract suspend fun childHasReferences(id: Long): Boolean

}
