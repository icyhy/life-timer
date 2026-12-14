package org.lifetimer.app

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract as Documents
import android.provider.DocumentsContract.Document as Doc
import java.io.File
import java.io.InputStream

internal class LocalSyncTree(private val resolver:ContentResolver,private val tree:Uri):SyncTree {
    private val root=Documents.getTreeDocumentId(tree)
    init {
        require(tree.scheme=="content" && tree.authority=="com.android.externalstorage.documents" &&
            tree.pathSegments==listOf("tree",root) && tree.query==null && tree.fragment==null &&
            root.substringBefore(':').matches(Regex("[A-Za-z0-9_-]+")) && ':' in root && root.count { it==':' }==1) { "仅支持系统本地存储的目录授权" }
        val parts=root.substringAfter(':').split('/')
        require(parts.all(::safe) && parts.last()=="人生计时器" && !parts.first().equals("Android",true)) { "请选择名为「人生计时器」的专属子目录，不要选择 Vault 根目录" }
    }
    private fun safe(name:String)=name.isNotBlank() && !name.startsWith('.') && name.none { it=='/' || it=='\\' || it==':' || it.isISOControl() }
    private fun uri(id:String)=Documents.buildDocumentUriUsingTree(tree,id)
    private fun children(parent:String):Map<String,Boolean> {
        val children=Documents.buildChildDocumentsUriUsingTree(tree,parent)
        val cols=arrayOf(Doc.COLUMN_DISPLAY_NAME,Doc.COLUMN_DOCUMENT_ID,Doc.COLUMN_MIME_TYPE,Doc.COLUMN_FLAGS)
        val cursor=requireNotNull(resolver.query(children,cols,null,null,null)) { "无法列出目录" }
        return cursor.use { rows -> buildMap {
            require(!rows.extras.getBoolean(Documents.EXTRA_LOADING) && rows.extras.getString(Documents.EXTRA_ERROR)==null) { "目录列表不完整" }
            while(rows.moveToNext()) {
                require(rows.position<4096) { "目录条目过多" }
                val name=rows.getString(0) ?: error("缺少文件名")
                if(!safe(name)) continue
                require(rows.getString(1)=="$parent/$name" && name !in this) { "不明确的子文档 $name" }
                require(rows.getInt(3) and Doc.FLAG_VIRTUAL_DOCUMENT==0) { "不支持虚拟文档" }
                put(name,rows.getString(2)==Doc.MIME_TYPE_DIR)
            }
        } }
    }
    private fun create(parent:String,name:String,mime:String):Uri {
        val result=requireNotNull(Documents.createDocument(resolver,uri(parent),mime,name)) { "无法创建 $name" }
        require(result==uri("$parent/$name")) { "系统更改了文件名，已停止同步" }; return result
    }
    private fun folder(path:String,createMissing:Boolean):String? {
        require(path in syncFolders || path=="附件")
        var current=root
        for(name in path.split('/')) {
            val listing=children(current)
            when(listing[name]) {
                true -> Unit
                false -> error("$name 不是目录")
                null -> if(createMissing) create(current,name,Doc.MIME_TYPE_DIR) else return null
            }; current+="/$name"
        }; return current
    }
    override fun paths():Set<String> = buildSet {
        for(group in syncFolders+"附件") {
            val parent=folder(group,false) ?: continue
            for((name,isDir) in children(parent)) if(!isDir) {
                val path="$group/$name"
                if(syncPhoto.matches(path) || group!="附件" && name.endsWith(".md",true)) add(path)
            }
        }
    }
    private fun checkPath(path:String) {
        require(safe(path.substringAfterLast('/')) && (syncPhoto.matches(path) || path.substringBeforeLast('/') in syncFolders && path.endsWith(".md",true))) { "非同步路径" }
    }
    override fun open(path:String):InputStream? {
        checkPath(path); val parent=folder(path.substringBeforeLast('/'),false) ?: return null
        val name=path.substringAfterLast('/'); val dir=children(parent)[name] ?: return null
        require(!dir); return requireNotNull(resolver.openInputStream(uri("$parent/$name"))) { "无法读取 $path" }
    }
    override fun put(path:String,expected:String?,input:InputStream) {
        checkPath(path); val photo=syncPhoto.matches(path); val max=if(photo) BackupZip.photoLimit else BackupZip.mib.toLong()
        val parent=folder(path.substringBeforeLast('/'),true)!!; val name=path.substringAfterLast('/')
        require(open(path)?.use { signature(it,max) }==expected && (!photo || expected==null)) { "$path: 已变化，拒绝覆盖" }
        val dest=if(expected==null) create(parent,name,if(photo) "application/octet-stream" else "text/markdown") else uri("$parent/$name")
        requireNotNull(resolver.openOutputStream(dest,"rwt")) { "无法写入 $path" }.use { BackupZip.transfer(input,it,max) }
    }
}

internal class SyncBinding(private val context:Context,private val db:LifeDb) {
    private val prefs=context.getSharedPreferences("m3-directory",0)
    val selected:Uri? get()=prefs.getString("tree",null)?.let(Uri::parse)
    private val flags=Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    fun bind(uri:Uri) {
        LocalSyncTree(context.contentResolver,uri)
        val previous=selected
        context.contentResolver.takePersistableUriPermission(uri,flags)
        require(context.contentResolver.persistedUriPermissions.any { it.uri==uri && it.isReadPermission && it.isWritePermission }) { "未取得持久读写授权" }
        require(prefs.edit().putString("tree",uri.toString()).commit()) { "无法保存目录授权" }
        if(previous!=null && previous!=uri) try { context.contentResolver.releasePersistableUriPermission(previous,flags) } catch(_:SecurityException) { }
    }
    fun session(uri:Uri):DirectorySync {
        require(uri==selected) { "目录绑定已改变" }
        val key=BackupZip.hex(BackupZip.digest().apply { update(uri.toString().toByteArray()) })
        return DirectorySync(db,File(context.filesDir,"photos"),context.cacheDir,File(context.noBackupFilesDir,"m3/$key"),LocalSyncTree(context.contentResolver,uri))
    }
}
