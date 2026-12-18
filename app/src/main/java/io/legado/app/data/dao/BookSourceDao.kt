package io.legado.app.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import io.legado.app.constant.AppPattern
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.BookSourceCheckState
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.utils.cnCompare
import io.legado.app.utils.splitNotBlank
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private const val BOOK_SOURCE_NO_GROUP_FILTER = """
trim(coalesce(bookSourceGroup, ''), $GROUP_TRIM_CHARACTERS) in ('', '未分组')
"""

@Dao
interface BookSourceDao {

    @Query("select * from book_sources_part order by customOrder asc")
    fun flowAll(): Flow<List<BookSourcePart>>

    @Query(
        """select bp.*
        from book_sources b join book_sources_part bp on b.bookSourceUrl = bp.bookSourceUrl 
        where b.bookSourceName like '%' || :searchKey || '%'
        or b.bookSourceGroup like '%' || :searchKey || '%'
        or b.bookSourceUrl like '%' || :searchKey || '%'
        or b.bookSourceComment like '%' || :searchKey || '%' 
        order by b.customOrder asc"""
    )
    fun flowSearch(searchKey: String): Flow<List<BookSourcePart>>

    @Query(
        """select bp.*
        from book_sources b join book_sources_part bp on b.bookSourceUrl = bp.bookSourceUrl
        where b.bookSourceName like '%' || :searchKey || '%'
        or b.bookSourceGroup like '%' || :searchKey || '%'
        or b.bookSourceUrl like '%' || :searchKey || '%'
        or b.bookSourceComment like '%' || :searchKey || '%'
        or bp.checkDetail like '%' || :searchKey || '%'
        order by b.customOrder asc"""
    )
    fun flowSearchWithCheckDetail(searchKey: String): Flow<List<BookSourcePart>>

    @Query(
        """select * from book_sources 
        where bookSourceName like '%' || :searchKey || '%'
        or bookSourceGroup like '%' || :searchKey || '%'
        or bookSourceUrl like '%' || :searchKey || '%'
        or bookSourceComment like '%' || :searchKey || '%' 
        order by customOrder asc"""
    )
    fun search(searchKey: String): List<BookSource>

    @Query(
        """select bp.*
        from book_sources b join book_sources_part bp on b.bookSourceUrl = bp.bookSourceUrl 
        where b.enabled = 1 
        and (b.bookSourceName like '%' || :searchKey || '%' 
        or b.bookSourceGroup like '%' || :searchKey || '%' 
        or b.bookSourceUrl like '%' || :searchKey || '%'  
        or b.bookSourceComment like '%' || :searchKey || '%')
        order by b.customOrder asc"""
    )
    fun flowSearchEnabled(searchKey: String): Flow<List<BookSourcePart>>

    @Query(
        """select t2.* from book_sources_part as t2
        where """ + NON_EMPTY_SOURCE_GROUP_CONDITION + """
        """ + SOURCE_GROUP_MEMBERSHIP_FILTER + """
        order by t2.customOrder asc"""
    )
    fun flowGroupSearch(sourceGroup: String): Flow<List<BookSourcePart>>

    @Query(
        """select t2.* from book_sources as t2
        where """ + NON_EMPTY_SOURCE_GROUP_CONDITION + """
        """ + SOURCE_GROUP_MEMBERSHIP_FILTER + """
        order by t2.customOrder asc"""
    )
    fun groupSearch(sourceGroup: String): List<BookSource>

    @Query("select * from book_sources_part where enabled = 1 order by customOrder asc")
    fun flowEnabled(): Flow<List<BookSourcePart>>

    @Query("select * from book_sources_part where enabled = 0 order by customOrder asc")
    fun flowDisabled(): Flow<List<BookSourcePart>>

    @Query(
        """select * from book_sources_part 
        where enabledExplore = 1 and hasExploreUrl = 1 order by customOrder asc"""
    )
    fun flowExplore(): Flow<List<BookSourcePart>>

    @Query("select * from book_sources_part where hasLoginUrl = 1 order by customOrder asc")
    fun flowLogin(): Flow<List<BookSourcePart>>

    @Query(
        """select * from book_sources_part 
        where """ + BOOK_SOURCE_NO_GROUP_FILTER + """
        order by customOrder asc"""
    )
    fun flowNoGroup(): Flow<List<BookSourcePart>>

    @Query("select * from book_sources_part where enabledExplore = 1 order by customOrder asc")
    fun flowEnabledExplore(): Flow<List<BookSourcePart>>

    @Query("select * from book_sources_part where enabledExplore = 0 order by customOrder asc")
    fun flowDisabledExplore(): Flow<List<BookSourcePart>>

    @Query(
        """select * from book_sources_part 
        where enabledExplore = 1 
        and hasExploreUrl = 1 
        and (bookSourceGroup like '%' || :key || '%' 
            or bookSourceName like '%' || :key || '%') 
        order by customOrder asc"""
    )
    fun flowExplore(key: String): Flow<List<BookSourcePart>>

    @Query(
        """select t2.* from book_sources_part as t2
        where t2.enabledExplore = 1
        and t2.hasExploreUrl = 1
        and """ + NON_EMPTY_SOURCE_GROUP_CONDITION + """
        """ + SOURCE_GROUP_MEMBERSHIP_FILTER + """
        order by t2.customOrder asc"""
    )
    fun flowGroupExplore(sourceGroup: String): Flow<List<BookSourcePart>>

    @Query("select distinct bookSourceGroup from book_sources where trim(bookSourceGroup) <> ''")
    fun flowGroupsUnProcessed(): Flow<List<String>>

    @Query(
        """select distinct bookSourceGroup from book_sources 
        where enabled = 1 and trim(bookSourceGroup) <> ''"""
    )
    fun flowEnabledGroupsUnProcessed(): Flow<List<String>>

    @Query(
        """select distinct bookSourceGroup from book_sources 
        where enabledExplore = 1 
        and trim(exploreUrl) <> '' 
        and trim(bookSourceGroup) <> ''
        order by customOrder"""
    )
    fun flowExploreGroupsUnProcessed(): Flow<List<String>>

    @Query(
        """select * from book_sources 
        where bookSourceGroup like '%' || :group || '%' order by customOrder asc"""
    )
    fun getByGroup(group: String): List<BookSource>

    @Query(
        """select * from book_sources 
        where enabled = 1 
        and (bookSourceGroup = :group
            or bookSourceGroup like :group || ',%' 
            or bookSourceGroup like  '%,' || :group
            or bookSourceGroup like  '%,' || :group || ',%')
        order by customOrder asc"""
    )
    fun getEnabledByGroup(group: String): List<BookSource>

    @Query(
        """select t2.* from book_sources_part as t2
        where t2.enabled = 1
        """ + SOURCE_GROUP_MEMBERSHIP_FILTER + """
        order by t2.customOrder asc"""
    )
    fun getEnabledPartByGroup(sourceGroup: String): List<BookSourcePart>

    @Query(
        """select * from book_sources 
        where bookUrlPattern != 'NONE' and bookSourceType = :type order by customOrder asc"""
    )
    fun getEnabledByType(type: Int): List<BookSource>

    @Query("select * from book_sources where enabled = 1 and bookSourceUrl = :baseUrl")
    fun getBookSourceAddBook(baseUrl: String): BookSource?

    @get:Query(
        """select bp.* 
        from book_sources b join book_sources_part bp on b.bookSourceUrl = bp.bookSourceUrl
        where b.enabled = 1 
        and trim(b.bookUrlPattern) <> '' 
        and trim(b.bookUrlPattern) <> 'NONE' 
        order by b.customOrder"""
    )
    val hasBookUrlPattern: List<BookSourcePart>

    @get:Query("select * from book_sources where bookSourceGroup is null or bookSourceGroup = ''")
    val noGroup: List<BookSource>

    @get:Query("select * from book_sources order by customOrder asc")
    val all: List<BookSource>

    @get:Query("select * from book_sources_part order by customOrder asc")
    val allPart: List<BookSourcePart>

    @get:Query("select * from book_sources where enabled = 1 order by customOrder")
    val allEnabled: List<BookSource>

    @get:Query("select * from book_sources_part where enabled = 1 order by customOrder asc")
    val allEnabledPart: List<BookSourcePart>

    @get:Query("select * from book_sources where enabled = 0 order by customOrder")
    val allDisabled: List<BookSource>

    @get:Query(
        """select * from book_sources 
        where """ + BOOK_SOURCE_NO_GROUP_FILTER
    )
    val allNoGroup: List<BookSource>

    @get:Query("select * from book_sources where enabledExplore = 1 order by customOrder")
    val allEnabledExplore: List<BookSource>

    @get:Query("select * from book_sources where enabledExplore = 0 order by customOrder")
    val allDisabledExplore: List<BookSource>

    @get:Query("select * from book_sources where loginUrl is not null and loginUrl != ''")
    val allLogin: List<BookSource>

    @get:Query(
        """select bp.*
        from book_sources b join book_sources_part bp on b.bookSourceUrl = bp.bookSourceUrl 
        where b.enabled = 1 and b.bookSourceType = 0 order by b.customOrder"""
    )
    val allTextEnabledPart: List<BookSourcePart>

    @get:Query(
        """select distinct bookSourceGroup from book_sources 
        where trim(bookSourceGroup) <> ''"""
    )
    val allGroupsUnProcessed: List<String>

    @get:Query(
        """select distinct bookSourceGroup from book_sources 
        where enabled = 1 and trim(bookSourceGroup) <> ''"""
    )
    val allEnabledGroupsUnProcessed: List<String>

    @Query("select * from book_sources where bookSourceUrl = :key")
    fun getBookSource(key: String): BookSource?

    @Query("select * from book_sources where bookSourceUrl in (:keys)")
    fun getBookSources(keys: List<String>): List<BookSource>

    /**
     * 检验书源专用：分批读取全部待检源，规避 SQLite 的 IN 参数上限。
     * 逐条 getBookSource 会让几千条源产生上万次 SQLite 往返，这是检验启动慢的一大损耗。
     */
    @Transaction
    fun getCheckSources(urls: List<String>): List<BookSource> {
        val result = ArrayList<BookSource>()
        urls.chunked(900) { part -> result.addAll(getBookSources(part)) }
        return result
    }

    /** 检验专用：分批读取待检源对应的检验状态 */
    @Transaction
    fun getCheckStates(urls: List<String>): List<BookSourceCheckState> {
        val result = ArrayList<BookSourceCheckState>()
        urls.chunked(900) { part -> result.addAll(getCheckStatesChunk(part)) }
        return result
    }

    @Query("select * from book_source_check_states where bookSourceUrl in (:urls)")
    fun getCheckStatesChunk(urls: List<String>): List<BookSourceCheckState>

    @Query("select * from book_sources_part where bookSourceUrl = :key")
    fun getBookSourcePart(key: String): BookSourcePart?

    /** 检验专用：分批读取书源精简信息，规避 SQLite 的 IN 参数上限 */
    @Transaction
    fun getBookSourceParts(keys: List<String>): List<BookSourcePart> {
        val result = ArrayList<BookSourcePart>()
        keys.chunked(900) { part -> result.addAll(getBookSourcePartsChunk(part)) }
        return result
    }

    @Query("select * from book_sources_part where bookSourceUrl in (:keys)")
    fun getBookSourcePartsChunk(keys: List<String>): List<BookSourcePart>

    @Query("select count(*) from book_sources")
    fun allCount(): Int

    @Query("SELECT EXISTS(select 1 from book_sources where bookSourceUrl = :key)")
    fun has(key: String): Boolean

    @Query("select mainJs from book_sources where bookSourceUrl = :key")
    fun getMainJs(key: String): String?

    fun hasJsSource(key: String): Boolean {
        return !getMainJs(key).isNullOrBlank()
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertSources(vararg bookSource: BookSource)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveCheckStates(vararg states: BookSourceCheckState)

    @Query("select * from book_source_check_states")
    fun allCheckStates(): List<BookSourceCheckState>

    @Query("select * from book_source_check_states where bookSourceUrl = :url")
    fun getCheckState(url: String): BookSourceCheckState?

    @Transaction
    fun insert(vararg bookSource: BookSource) {
        insertSources(*bookSource)
        saveCheckStates(*bookSource.map { BookSourceCheckState(it.bookSourceUrl) }.toTypedArray())
    }

    @Update
    fun updateSources(vararg bookSource: BookSource)

    @Transaction
    fun update(vararg bookSource: BookSource) {
        for (source in bookSource) {
            val current = getBookSource(source.bookSourceUrl) ?: continue
            updateSources(source)
            if (current.checkContent() != source.checkContent()) {
                saveCheckStates(BookSourceCheckState(source.bookSourceUrl))
            }
        }
    }

    /** Commit the entire queue before starting any network request. */
    @Transaction
    fun beginCheck(sources: List<BookSourcePart>): List<BookSourcePart> = sources.map { selected ->
        val current = getBookSourcePart(selected.bookSourceUrl)
        if (current == null || current.lastUpdateTime != selected.lastUpdateTime ||
            current.checkRevision != selected.checkRevision) {
            selected.copy()
        } else {
            val state = BookSourceCheckState(selected.bookSourceUrl, sourceRevision = current.sourceRevision)
            saveCheckStates(state)
            selected.copy(checkStatus = state.status, checkRevision = state.revision,
                checkedAt = 0, checkDetail = "")
        }
    }

    @Query("""update book_source_check_states set status = :status, detail = :detail,
        checkedAt = :checkedAt where bookSourceUrl = :url and revision = :revision and status = 'NEEDS_CHECK'""")
    fun finishCheck(url: String, revision: String, status: String, detail: String, checkedAt: Long): Int

    @Query("update book_sources set respondTime = :respondTime where bookSourceUrl = :url")
    fun updateRespondTime(url: String, respondTime: Long)

    @Transaction
    fun completeCheck(selected: BookSourcePart, status: String, detail: String, respondTime: Long): Boolean {
        val updated = finishCheck(selected.bookSourceUrl, selected.checkRevision, status,
            detail, System.currentTimeMillis())
        if (updated == 0) return false
        updateRespondTime(selected.bookSourceUrl, respondTime)
        return true
    }

    fun completeCheck(selected: BookSourcePart, passed: Boolean, detail: String, respondTime: Long): Boolean =
        completeCheck(selected,
            if (passed) BookSourceCheckState.PASSED else BookSourceCheckState.FAILED,
            detail, respondTime)

    @Delete
    fun delete(vararg bookSource: BookSource)

    @Query("delete from book_sources where bookSourceUrl = :key")
    fun delete(key: String)

    @Transaction
    fun delete(bookSources: List<BookSourcePart>) {
        for (bs in bookSources) {
            delete(bs.bookSourceUrl)
        }
    }

    @get:Query("select min(customOrder) from book_sources")
    val minOrder: Int

    @get:Query("select max(customOrder) from book_sources")
    val maxOrder: Int

    @get:Query(
        """select exists (select 1 
        from book_sources group by customOrder having count(customOrder) > 1)"""
    )
    val hasDuplicateOrder: Boolean

    @Query("update book_sources set enabled = :enable where bookSourceUrl = :bookSourceUrl")
    fun enable(bookSourceUrl: String, enable: Boolean)

    @Query("update book_sources set enabled = :enable where bookSourceUrl in (:urls)")
    fun enableByUrls(enable: Boolean, urls: List<String>)

    @Transaction
    fun enable(enable: Boolean, bookSources: List<BookSourcePart>) {
        bookSources.map { it.bookSourceUrl }.chunked(900) { enableByUrls(enable, it) }
    }

    @Query("update book_sources set enabledExplore = :enable where bookSourceUrl = :bookSourceUrl")
    fun enableExplore(bookSourceUrl: String, enable: Boolean)

    @Query("update book_sources set enabledExplore = :enable where bookSourceUrl in (:urls)")
    fun enableExploreByUrls(enable: Boolean, urls: List<String>)

    @Transaction
    fun enableExplore(enable: Boolean, bookSources: List<BookSourcePart>) {
        bookSources.map { it.bookSourceUrl }.chunked(900) { enableExploreByUrls(enable, it) }
    }

    @Query(
        """update book_sources 
        set customOrder = :customOrder where bookSourceUrl = :bookSourceUrl"""
    )
    fun upOrder(bookSourceUrl: String, customOrder: Int)

    @Transaction
    fun upOrder(bookSources: List<BookSourcePart>) {
        for (bs in bookSources) {
            upOrder(bs.bookSourceUrl, bs.customOrder)
        }
    }

    fun upOrder(bookSource: BookSourcePart) {
        upOrder(bookSource.bookSourceUrl, bookSource.customOrder)
    }

    @Transaction
    fun upGroup(bookSourceUrl: String, bookSourceGroup: String) {
        val current = getBookSource(bookSourceUrl) ?: return
        if (current.bookSourceGroup != bookSourceGroup) update(current.copy(bookSourceGroup = bookSourceGroup))
    }

    @Transaction
    fun upGroup(bookSources: List<BookSourcePart>) {
        for (bs in bookSources) {
            bs.bookSourceGroup?.let { upGroup(bs.bookSourceUrl, it) }
        }
    }

    private fun dealGroups(list: List<String>): List<String> {
        val groups = linkedSetOf<String>()
        list.forEach {
            it.splitNotBlank(AppPattern.splitGroupRegex).forEach { group ->
                groups.add(group)
            }
        }
        return groups.sortedWith { o1, o2 ->
            o1.cnCompare(o2)
        }
    }

    fun allGroups(): List<String> = dealGroups(allGroupsUnProcessed)

    fun allEnabledGroups(): List<String> = dealGroups(allEnabledGroupsUnProcessed)

    fun flowGroups(): Flow<List<String>> {
        return flowGroupsUnProcessed().map { list ->
            dealGroups(list)
        }.flowOn(IO)
    }

    fun flowExploreGroups(): Flow<List<String>> {
        return flowExploreGroupsUnProcessed().map { list ->
            dealGroups(list)
        }.flowOn(IO)
    }

    fun flowEnabledGroups(): Flow<List<String>> {
        return flowEnabledGroupsUnProcessed().map { list ->
            dealGroups(list)
        }.flowOn(IO)
    }
}
