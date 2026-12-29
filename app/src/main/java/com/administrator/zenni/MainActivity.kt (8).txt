package com.administrator.zenni

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch

data class Msg(val text:String,val user:Boolean,val tag:String?=null)
data class Chat(val id:Int,var title:String,val msgs:MutableList<Msg> = mutableStateListOf(),var pinned:Boolean=false,var archived:Boolean=false)

val Gold=Color(0xFFD4AF37); val Bg=Color(0xFF0B0B0F); val Panel=Color(0xFF17171F)

fun localReply(msg:String,count:Int):Pair<String,String>{
 val m=msg.lowercase().trim()
 val greet=listOf("Hey. I am here.","Yo. What do you need?","Hey Administrator.","Here. Say it.","What's up. Talk to me.")
 return when{
  m in listOf("hi","hello","hey","heloo","helo","what's up","whats up") -> greet[count%greet.size]+" Ask me something, or give me one word for its meaning." to "Local"
  m.contains("code")||m.length>140 -> "That needs my Deep brain. API connects in the next step, then I will save the answer so I can answer locally next time." to "Deep"
  !m.contains(" ") -> "$msg\n\nDictionary brain connects next. For now I am just proving the design works." to "Local"
  else -> "I heard you: \"$msg\"\n\nLocal brain is still being built, so I am not faking a smart answer yet." to "Local"
 }
}

@Composable fun Orb(size:Dp){
 Canvas(Modifier.size(size)){
  val c=center; val r=this.size.minDimension/2
  drawCircle(Brush.radialGradient(listOf(Color.White,Color(0xFFFFE9A8),Gold,Color(0xFF7A5A00)),center=Offset(c.x-r*0.35f,c.y-r*0.35f),radius=r*1.4f),radius=r)
 }
}

class MainActivity:ComponentActivity(){
 override fun onCreate(b:Bundle?){super.onCreate(b);setContent{ZenniApp()}}
}

@OptIn(ExperimentalMaterial3Api::class,ExperimentalFoundationApi::class)
@Composable fun ZenniApp(){
 var dark by remember{mutableStateOf(true)}
 val chats=remember{mutableStateListOf(Chat(1,"New chat"))}
 var currentId by remember{mutableStateOf(1)}
 var nextId by remember{mutableStateOf(2)}
 var input by remember{mutableStateOf("")}
 var greetCount by remember{mutableStateOf(0)}
 var menuChat by remember{mutableStateOf<Chat?>(null)}
 var renameChat by remember{mutableStateOf<Chat?>(null)}
 var renameText by remember{mutableStateOf("")}
 val drawer=rememberDrawerState(DrawerValue.Closed)
 val scope=rememberCoroutineScope()
 val listState=rememberLazyListState()
 val chat=chats.firstOrNull{it.id==currentId}?:chats.first()
 val bg=if(dark)Bg else Color(0xFFFFF8EC); val fg=if(dark)Color.White else Color(0xFF1A1A1A)
 fun newChat(){val c=Chat(nextId++,"New chat");chats.add(0,c);currentId=c.id;input=""}
 ModalNavigationDrawer(drawerState=drawer,drawerContent={
  ModalDrawerSheet(drawerContainerColor=if(dark)Panel else Color.White,modifier=Modifier.width(300.dp)){
   Column(Modifier.padding(18.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){Orb(34.dp);Spacer(Modifier.width(10.dp));Text("Zenni",color=Gold,fontSize=24.sp,fontWeight=FontWeight.Bold)}
    Spacer(Modifier.height(16.dp))
    Button(onClick={newChat();scope.launch{drawer.close()}},colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Color.Black),shape=RoundedCornerShape(50),modifier=Modifier.fillMaxWidth()){Text("+  New chat",fontWeight=FontWeight.Bold)}
    Spacer(Modifier.height(14.dp));Text("Chats  (long-press for options)",color=Color.Gray,fontSize=12.sp);Spacer(Modifier.height(8.dp))
    LazyColumn{
     items(chats.filter{!it.archived}.sortedByDescending{it.pinned},key={it.id}){c->
      Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if(c.id==currentId)Gold.copy(alpha=0.16f) else Color.Transparent)
       .combinedClickable(onClick={currentId=c.id;scope.launch{drawer.close()}},onLongClick={menuChat=c}).padding(12.dp),verticalAlignment=Alignment.CenterVertically){
       Text(if(c.pinned)"📌 " else "",fontSize=13.sp)
       Text(c.title,color=fg,maxLines=1,modifier=Modifier.weight(1f))
      }
     }
    }
   }
  }
 }){
  Column(Modifier.fillMaxSize().background(bg).statusBarsPadding()){
   Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
    IconButton(onClick={scope.launch{drawer.open()}}){Text("☰",color=Gold,fontSize=22.sp)}
    IconButton(onClick={dark=!dark}){Text(if(dark)"☀" else "☾",color=Gold,fontSize=20.sp)}
    Row(Modifier.weight(1f),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){Orb(26.dp);Spacer(Modifier.width(8.dp));Text("Zenni",color=Gold,fontSize=24.sp,fontWeight=FontWeight.Bold)}
    IconButton(onClick={newChat()}){Text("✎",color=Gold,fontSize=20.sp)}
   }
   Box(Modifier.fillMaxWidth().height(1.dp).background(Gold.copy(alpha=0.6f)))
   Box(Modifier.weight(1f)){
    if(chat.msgs.isEmpty()){
     Column(Modifier.align(Alignment.Center),horizontalAlignment=Alignment.CenterHorizontally){Orb(92.dp);Spacer(Modifier.height(14.dp));Text("Zenni",color=Gold,fontSize=40.sp,fontWeight=FontWeight.Bold);Text("Ask. One word works too.",color=Color.Gray)}
    }else{
     LazyColumn(state=listState,modifier=Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
      items(chat.msgs){m->
       Column(Modifier.fillMaxWidth(),horizontalAlignment=if(m.user)Alignment.End else Alignment.Start){
        Box(Modifier.widthIn(max=320.dp).clip(RoundedCornerShape(22.dp))
         .background(if(m.user)Gold.copy(alpha=if(dark)0.18f else 0.35f) else if(dark)Panel else Color(0xFFF1E7D0))
         .border(1.dp,if(m.user)Gold else Color.Transparent,RoundedCornerShape(22.dp)).padding(horizontal=16.dp,vertical=12.dp)){
         Text(m.text,color=fg,fontSize=16.sp)
        }
        if(m.tag!=null)Text("Zenni • ${m.tag}",color=Color.Gray,fontSize=11.sp,modifier=Modifier.padding(start=8.dp,top=3.dp))
       }
      }
     }
     val farUp by remember{derivedStateOf{listState.firstVisibleItemIndex<chat.msgs.size-3}}
     if(farUp&&chat.msgs.size>4){
      SmallFloatingActionButton(onClick={scope.launch{listState.animateScrollToItem(chat.msgs.size-1)}},containerColor=Gold,contentColor=Color.Black,modifier=Modifier.align(Alignment.BottomCenter).padding(bottom=10.dp)){Text("↓",fontSize=18.sp)}
     }
    }
   }
   Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),verticalAlignment=Alignment.Bottom){
    Box(Modifier.weight(1f).clip(RoundedCornerShape(28.dp)).background(if(dark)Panel else Color.White).border(1.dp,Gold.copy(alpha=0.55f),RoundedCornerShape(28.dp)).padding(horizontal=6.dp)){
     TextField(value=input,onValueChange={input=it},placeholder={Text("Message Zenni...",color=Color.Gray)},maxLines=5,
      colors=TextFieldDefaults.colors(focusedContainerColor=Color.Transparent,unfocusedContainerColor=Color.Transparent,focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent,focusedTextColor=fg,unfocusedTextColor=fg,cursorColor=Gold),
      modifier=Modifier.fillMaxWidth())
    }
    Spacer(Modifier.width(8.dp))
    val has=input.isNotBlank()
    Box(Modifier.size(52.dp).clip(CircleShape).background(if(has)Gold else Color(0xFF555555)).clickable(enabled=has){
      val msg=input.trim();input=""
      if(chat.title=="New chat")chat.title=msg.take(28)
      chat.msgs.add(Msg(msg,true))
      val (reply,tag)=localReply(msg,greetCount);greetCount++
      chat.msgs.add(Msg(reply,false,tag))
      scope.launch{listState.animateScrollToItem(chat.msgs.size-1)}
     },contentAlignment=Alignment.Center){Text("➤",color=Color.Black,fontSize=20.sp)}
   }
  }
 }
 menuChat?.let{c->
  AlertDialog(onDismissRequest={menuChat=null},title={Text(c.title)},text={Column{
   TextButton(onClick={renameText=c.title;renameChat=c;menuChat=null}){Text("Rename")}
   TextButton(onClick={c.pinned=!c.pinned;menuChat=null}){Text(if(c.pinned)"Unpin" else "Pin")}
   TextButton(onClick={c.archived=true;if(currentId==c.id)newChat();menuChat=null}){Text("Archive")}
   TextButton(onClick={chats.remove(c);if(chats.isEmpty())chats.add(Chat(nextId++,"New chat"));currentId=chats.first().id;menuChat=null}){Text("Delete",color=Color.Red)}
  }},confirmButton={TextButton(onClick={menuChat=null}){Text("Close")}})
 }
 renameChat?.let{c->
  AlertDialog(onDismissRequest={renameChat=null},title={Text("Rename chat")},text={TextField(value=renameText,onValueChange={renameText=it},singleLine=true)},
   confirmButton={TextButton(onClick={if(renameText.isNotBlank())c.title=renameText.trim();renameChat=null}){Text("Save")}},
   dismissButton={TextButton(onClick={renameChat=null}){Text("Cancel")}})
 }
}
