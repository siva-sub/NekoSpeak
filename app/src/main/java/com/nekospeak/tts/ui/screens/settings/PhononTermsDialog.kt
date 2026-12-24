package com.nekospeak.tts.ui.screens.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.nekospeak.tts.data.*
import com.nekospeak.tts.i18n.Text

@Composable internal fun PhononTermsDialog(model:String,onCancel:()->Unit,onAccepted:()->Unit){
    val context=LocalContext.current;val links=LocalUriHandler.current;var consent by remember(model){mutableStateOf(false)}
    AlertDialog(onDismissRequest=onCancel,title={Text("Before using Phonon")},text={Column(Modifier.verticalScroll(rememberScrollState())){
        Text("Gradium licenses these model weights under CC BY-NC 4.0: noncommercial use only, with attribution. This applies to the English and multilingual conversions. Accepting does not upload audio or authorize cloning another person’s voice.")
        TextButton(onClick={links.openUri(PhononImport.LICENSE)}){Text("Read CC BY-NC 4.0")}
        TextButton(onClick={links.openUri(if(model==PhononLibrary.MULTI)"https://huggingface.co/melser/phonon-40m-multilingual-onnx" else PhononImport.SOURCE)}){Text("Read model card and credits")}
        Row{Checkbox(consent,{consent=it});Text("I agree to these model terms for my use.")}
    }},confirmButton={Button(enabled=consent,onClick={PhononTerms.accept(context,model);onAccepted()}){Text("Agree and continue")}},dismissButton={TextButton(onClick=onCancel){Text("Not now")}})
}
