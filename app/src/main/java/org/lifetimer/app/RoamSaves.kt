package org.lifetimer.app

import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class LakeLook(val style:String,val light:String,val still:Boolean) {
    fun applyTo(dream:Dream)=dream.copy(style=style,light=light,still=still)
}
private fun Dream.look()=LakeLook(style,light,still)

internal class RoamSaves : ViewModel() {
    private var tail:Job?=null
    private val looks=mutableStateMapOf<String,LakeLook>()
    var completed by mutableIntStateOf(0)
        private set
    var saving by mutableStateOf(false)
        private set
    var editorDone by mutableStateOf("")

    fun display(dream:Dream)=looks[dream.id]?.applyTo(dream) ?: dream

    fun reconcile(dreams:List<Dream>) {
        if(tail?.isActive==true) return
        for(id in looks.keys.toList()) {
            val stored=dreams.find { it.id==id }
            if(stored==null || stored.deleted || stored.look()==looks[id]) looks.remove(id)
        }
    }

    private fun enqueue(action:suspend ()->Unit) {
        val previous=tail
        tail=viewModelScope.launch {
            previous?.join()
            try { action() } finally { completed++ }
        }
    }

    fun changeScene(vm:LifeViewModel,shown:Dream,change:Dream) {
        val latest=display(shown)
        val look=LakeLook(if(change.style!=shown.style) change.style else latest.style,
            if(change.light!=shown.light) change.light else latest.light,
            if(change.still!=shown.still) change.still else latest.still)
        if(look==latest.look()) return
        looks[shown.id]=look
        enqueue {
            try {
                val stored=vm.snapshot.value.dreams.find { it.id==shown.id && !it.deleted } ?: return@enqueue
                vm.saveDream(look.applyTo(stored))
            }
            catch(cancel:CancellationException) { throw cancel }
            catch(error:Exception) {
                if(looks[shown.id]===look) looks.remove(shown.id)
                vm.messages.emit("湖景未保存："+(error.message ?: "请重试"))
            }
        }
    }

    fun save(vm:LifeViewModel,dream:Dream,additions:List<Uri> = emptyList(),fromEditor:Boolean=false) {
        if(saving) return
        saving=true
        val visible=display(dream)
        enqueue {
            try {
                vm.saveDream(visible,additions)
                if(fromEditor) editorDone=dream.id
            } catch(cancel:CancellationException) { throw cancel }
            catch(error:Exception) { vm.messages.emit("梦想未保存："+(error.message ?: "请重试")) }
            finally { saving=false }
        }
    }
}
