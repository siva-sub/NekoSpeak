package com.nekospeak.tts.data

import android.content.Context

/** A local acknowledgement for these pinned model distributions, never permission to upload audio. */
object PhononTerms {
    fun required(id:String)=id==PhononImport.ID || id==PhononLibrary.MULTI
    private fun key(id:String)= "$id:" + if(id==PhononLibrary.MULTI) "9375004a" else "d6bddbc8"
    private fun store(c:Context)=c.getSharedPreferences("model_terms",Context.MODE_PRIVATE)
    fun allowed(c:Context,id:String)=!required(id) || store(c).getBoolean(key(id),false)
    fun accept(c:Context,id:String){require(required(id));store(c).edit().putBoolean(key(id),true).apply()}
}
