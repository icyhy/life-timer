package org.lifetimer.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.Properties

internal fun token(vararg fields:String):String {
    val digest=MessageDigest.getInstance("SHA-256")
    fields.forEach { field ->
        val bytes=field.toByteArray()
        digest.update("${bytes.size}:".toByteArray()); digest.update(bytes)
    }
    return digest.digest().joinToString("") { byte -> (byte.toInt() and 255).toString(16).padStart(2,'0') }
}

internal data class MemoryRef(val key:String,val hash:String,val watches:Set<String>)
internal data class Grant(val ref:MemoryRef,val last:Long?=null)
internal data class HomePrefs(val enabled:Boolean=false,val scene:Scene=Scene.AUTO,val still:Boolean=false,
    val grants:Map<String,Grant> = emptyMap(),val styles:Map<String,EventStyle> = emptyMap()) {
    fun styleFor(id:String)=styles[token("event",id)] ?: EventStyle()
    fun withStyle(id:String,style:EventStyle):HomePrefs {
        val key=token("event",id)
        return copy(styles=if(style.theme==HomeTheme.ORIGINAL) styles-key else styles+(key to style))
    }
    fun allowed(ref:MemoryRef)=grants[ref.key]?.ref==ref
    fun permit(ref:MemoryRef,allow:Boolean)=when {
        !allow -> copy(grants=grants-ref.key)
        allowed(ref) -> this
        else -> copy(grants=grants+(ref.key to Grant(ref)))
    }
    fun invalidate(key:String)=copy(grants=grants.filterValues { key !in it.ref.watches })
    fun seen(ref:MemoryRef,day:Long)=if(enabled && allowed(ref)) copy(grants=grants+(ref.key to Grant(ref,day))) else this
    fun pick(pool:List<MemoryRef>,day:Long):MemoryRef? {
        if(!enabled) return null
        val eligible=pool.filter(::allowed)
        eligible.find { grants.getValue(it.key).last==day }?.let { return it }
        val next=eligible.minWithOrNull(compareBy<MemoryRef> { grants.getValue(it.key).last }.thenBy { it.key }) ?: return null
        val last=grants.getValue(next.key).last
        return next.takeIf { last==null || (day>last && (eligible.size>1 || day-last>=7)) }
    }
}

internal class HomeFile(private val file:File) {
    private val current=MutableStateFlow(load())
    val state=current.asStateFlow()

    private fun load():HomePrefs = try {
        val rows=Properties().also { props -> file.inputStream().use(props::load) }
        val grants=rows.stringPropertyNames().filter { it.startsWith("grant.") }.associate { name ->
            val key=name.removePrefix("grant."); val (hash,last,watches)=rows.getProperty(name).split(':')
            val ref=MemoryRef(key,hash,watches.split(',').toSet())
            require(key in ref.watches && (ref.watches+hash).all { it.matches(Regex("[0-9a-f]{64}")) })
            key to Grant(ref,last.takeIf(String::isNotEmpty)?.toLong())
        }
        val styles=rows.stringPropertyNames().filter { it.startsWith("style.") }.mapNotNull { name ->
            EventStyle.decode(rows.getProperty(name))?.let { name.removePrefix("style.") to it }
        }.toMap()
        HomePrefs(rows.getProperty("enabled").toBooleanStrict(),Scene.valueOf(rows.getProperty("scene")),
            rows.getProperty("still").toBooleanStrict(),grants,styles)
    } catch (_:Exception) { HomePrefs() }

    @Synchronized fun update(change:(HomePrefs)->HomePrefs) {
        val next=change(current.value); if(next==current.value) return
        val rows=buildString {
            appendLine("enabled=${next.enabled}"); appendLine("scene=${next.scene.name}"); appendLine("still=${next.still}")
            next.styles.forEach { (key,style) -> appendLine("style.$key=${style.encode()}") }
            next.grants.forEach { (key,grant) -> appendLine("grant.$key=${grant.ref.hash}:${grant.last ?: ""}:${grant.ref.watches.joinToString(",")}") }
        }
        val staging=File(file.parentFile,file.name+".tmp")
        try {
            staging.outputStream().use { it.write(rows.toByteArray()); it.fd.sync() }
            Files.move(staging.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            FileChannel.open(file.parentFile!!.toPath(),StandardOpenOption.READ).use { it.force(true) }
            current.value=next
        } finally { staging.delete() }
    }
}
