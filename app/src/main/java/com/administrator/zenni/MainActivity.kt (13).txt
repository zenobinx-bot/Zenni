package com.administrator.zenni

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.rotate
import kotlinx.coroutines.delay
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import kotlin.math.*

data class Msg(val text:String,val user:Boolean)
data class Chat(val id:Int,var title:String,val msgs:MutableList<Msg> = mutableStateListOf(),var pinned:Boolean=false,var archived:Boolean=false)

val Gold=Color(0xFFA78BFA); val GoldLight=Color(0xFFC4B5FD)
val Bg=Color(0xFF150B26); val Panel=Color(0xFF2B1C4E); val Panel2=Color(0xFF36235F)
val Cream=Color(0xFFF0EAFF); val Muted=Color(0xFF9D8FC4)
val LightBg=Color(0xFFF4EFFF); val LightPanel=Color(0xFFE4D9FF)

fun reply(msg:String,count:Int):String{
 val m=msg.lowercase().trim().trim('.','!','?')
 val greet=listOf("Hey. I am here.","Yo. What do you need?","Hey Administrator.","Here. Say it.","What's up. Talk to me.","Present. Go on.","Mm. Listening.","You called. Speak.")
 val again=listOf("Again? I heard you the first time.","Still here. Say the real thing.","That is repeat number ${count+1}. New words now.","I am not going anywhere. Talk.","Okay, greeting received. Next.","You testing me? I pass. Continue.")
 return when{
  m in listOf("hi","hello","hey","heloo","helo","what's up","whats up","yo") -> if(count<greet.size) greet[count] else again[(count-greet.size)%again.size]
  m in listOf("no","nope","nah") -> listOf("No means no. Moving on.","Understood. Dropped.","Fine. Next thing.")[count%3]
  m in listOf("mm","mmm","hmm") -> listOf("A classic hum. What's behind it?","Mm received. Translate it for me.","Thinking, or stalling?")[count%3]
  m=="end" -> "Ended. I remember that one, it was just now. Want a different angle on it?"
  !m.contains(" ") -> "$msg\n\nDictionary brain connects in the next layer. I will not fake a meaning before it is loaded."
  else -> "I heard you.\n\nLocal brain is still being built, so I am not faking a smart answer yet. Deep brain connects with the API layer."
 }
}

@Composable fun Orb(size:Dp){
 Image(painterResource(R.drawable.zenni_cat),contentDescription="Zenni",
  modifier=Modifier.size(size).clip(RoundedCornerShape(14.dp)),contentScale=ContentScale.Crop)
}
@Composable fun LoadingCat(size:Dp){
 val t=rememberInfiniteTransition(label="load")
 val angle by t.animateFloat(0f,360f,infiniteRepeatable(tween(1400,easing=LinearEasing)),label="spin")
 Box(Modifier.size(size),contentAlignment=Alignment.Center){
  Canvas(Modifier.fillMaxSize().rotate(angle)){
   val c=center; val r=this.size.minDimension/2
   val arcs=listOf(Triple(-80f,95f,Color(0xFFC4B5FD)),Triple(35f,55f,Color(0xFF7C3AED)),
    Triple(115f,80f,Color(0xFFE9E2FF)),Triple(220f,45f,Color(0xFF8B5CF6)))
   for((start,sweep,col) in arcs){
    drawArc(col,start,sweep,false,Offset(c.x-r*.88f,c.y-r*.88f),
     androidx.compose.ui.geometry.Size(r*1.76f,r*1.76f),
     style=androidx.compose.ui.graphics.drawscope.Stroke(r*.16f,cap=StrokeCap.Round))
   }
  }
  Canvas(Modifier.size(size*.52f)){
   val w=this.size.width; val h=this.size.height
   val path=Path().apply{
    moveTo(w*.08f,h*.30f); lineTo(w*.16f,h*.04f); lineTo(w*.38f,h*.20f)
    quadraticBezierTo(w*.50f,h*.13f,w*.62f,h*.20f)
    lineTo(w*.84f,h*.04f); lineTo(w*.92f,h*.30f)
    quadraticBezierTo(w*.98f,h*.72f,w*.72f,h*.90f)
    quadraticBezierTo(w*.50f,h*1.0f,w*.28f,h*.90f)
    quadraticBezierTo(w*.02f,h*.72f,w*.08f,h*.30f); close()
   }
   drawPath(path,Color(0xFF6D28D9))
   drawPath(path,Color(0xFFC4B5FD),style=androidx.compose.ui.graphics.drawscope.Stroke(w*.045f))
   val cx=w/2; val cy=h*.58f; val sr=w*.13f
   val star=Path().apply{
    moveTo(cx,cy-sr); quadraticBezierTo(cx,cy,cx+sr,cy)
    quadraticBezierTo(cx,cy,cx,cy+sr); quadraticBezierTo(cx,cy,cx-sr,cy)
    quadraticBezierTo(cx,cy,cx,cy-sr); close()
   }
   drawPath(star,Color.White)
  }
 }
}

class MainActivity:ComponentActivity(){
 override fun onCreate(b:Bundle?){super.onCreate(b);setContent{App()}}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun App(){
 var dark by remember{mutableStateOf(true)}
 val bg=if(dark)Bg else LightBg; val panel=if(dark)Panel else LightPanel
 val fg=if(dark)Cream else Color(0xFF221243)
 val chats=remember{mutableStateListOf(Chat(1,"New chat"))}
 var currentId by remember{mutableStateOf(1)}; var nextId by remember{mutableStateOf(2)}
 var input by remember{mutableStateOf("")}; var search by remember{mutableStateOf("")}
 var showSettings by remember{mutableStateOf(false)}; var loading by remember{mutableStateOf(false)}; var apiKey by remember{mutableStateOf("")}
 val counts=remember{mutableStateMapOf<String,Int>()}
 val drawer=rememberDrawerState(DrawerValue.Closed); val scope=rememberCoroutineScope()
 val listState=rememberLazyListState(); val ctx=LocalContext.current
 val chat=chats.firstOrNull{it.id==currentId}?:chats.first()
 fun newChat(){val c=Chat(nextId++,"New chat");chats.add(0,c);currentId=c.id;scope.launch{drawer.close()}}
 fun send(){
  val t=input.trim(); if(t.isEmpty())return; input=""
  if(chat.msgs.isEmpty()) chat.title=t.take(34)
  chat.msgs.add(Msg(t,true))
  val key=t.lowercase().trim(); val n=counts[key]?:0; counts[key]=n+1
  loading=true
  scope.launch{listState.animateScrollToItem(chat.msgs.size);delay(1200);loading=false
   chat.msgs.add(Msg(reply(t,n),false));listState.animateScrollToItem(chat.msgs.size)}
 }
 ModalNavigationDrawer(drawerState=drawer,gesturesEnabled=true,drawerContent={
  ModalDrawerSheet(Modifier.width(330.dp),drawerContainerColor=if(dark)Color(0xFF120826) else LightBg){
   Column(Modifier.fillMaxSize().padding(18.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){Orb(44.dp);Spacer(Modifier.width(12.dp))
     Text("Z e n n i",color=Gold,fontSize=24.sp,fontFamily=FontFamily.Serif)
     Spacer(Modifier.weight(1f)); Text("✕",color=Muted,fontSize=20.sp,modifier=Modifier.clickable{scope.launch{drawer.close()}}.padding(8.dp))}
    Spacer(Modifier.height(18.dp))
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brush.horizontalGradient(listOf(GoldLight,Gold))).clickable{newChat()}.padding(16.dp),contentAlignment=Alignment.Center){
     Text("✎  New Chat",color=Color(0xFF1B0F33),fontWeight=FontWeight.Bold,fontSize=17.sp)}
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(panel).padding(14.dp),verticalAlignment=Alignment.CenterVertically){
     Text("⌕  ",color=Muted,fontSize=18.sp)
     BasicTextField(search,{search=it},Modifier.weight(1f),textStyle=TextStyle(color=fg,fontSize=16.sp),decorationBox={if(search.isEmpty())Text("Search chats",color=Muted);it()})}
    val shown=chats.filter{!it.archived&&(search.isEmpty()||it.title.contains(search,true))}
    LazyColumn(Modifier.weight(1f)){
     val pinned=shown.filter{it.pinned}; val recent=shown.filter{!it.pinned}
     if(pinned.isNotEmpty()){item{Text("P I N N E D",color=Muted,fontSize=12.sp,modifier=Modifier.padding(top=20.dp,bottom=8.dp))}
      items(pinned){c->ChatRow(c,c.id==currentId,fg){currentId=c.id;scope.launch{drawer.close()}}}}
     item{Text("R E C E N T",color=Muted,fontSize=12.sp,modifier=Modifier.padding(top=20.dp,bottom=8.dp))}
     items(recent){c->ChatRow(c,c.id==currentId,fg){currentId=c.id;scope.launch{drawer.close()}}}
    }
   }
  }
 }){
  Column(Modifier.fillMaxSize().background(bg)){
   Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
    IconText("☰",fg){scope.launch{drawer.open()}}
    Box(Modifier.clip(RoundedCornerShape(14.dp)).border(1.dp,Color(0xFF4C3480),RoundedCornerShape(14.dp)).padding(3.dp)){Orb(40.dp)}
    Spacer(Modifier.width(10.dp)); Text("Z e n n i",color=Gold,fontSize=23.sp,fontFamily=FontFamily.Serif)
    Spacer(Modifier.weight(1f))
    IconText("✎",Gold){newChat()}; IconText(if(dark)"☀" else "☾",Gold){dark=!dark}; IconText("⚙",Gold){showSettings=true}
   }
   HorizontalDivider(color=Color(0xFF32205C))
   Box(Modifier.weight(1f).fillMaxWidth()){
    if(chat.msgs.isEmpty()){
     Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
      Orb(150.dp); Spacer(Modifier.height(18.dp))
      Text("Zenni",color=Gold,fontSize=44.sp,fontWeight=FontWeight.Bold)
      Text("Ask. One word works too.",color=Muted,fontSize=16.sp)
     }
    } else {
     LazyColumn(state=listState,modifier=Modifier.fillMaxSize().padding(horizontal=14.dp),verticalArrangement=Arrangement.spacedBy(6.dp),contentPadding=PaddingValues(vertical=14.dp)){
      items(chat.msgs){m->
       if(m.user){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
         Box(Modifier.widthIn(max=280.dp).clip(RoundedCornerShape(22.dp,22.dp,6.dp,22.dp)).background(Color(0xFF2A1A4D)).border(1.dp,Color(0xFF6D4FC2),RoundedCornerShape(22.dp,22.dp,6.dp,22.dp)).padding(horizontal=16.dp,vertical=12.dp)){
          Text(m.text,color=fg,fontSize=16.sp)}}
       } else {
        var open by remember{mutableStateOf(true)}
        Row(Modifier.fillMaxWidth()){
         Orb(46.dp); Spacer(Modifier.width(8.dp))
         Column(Modifier.weight(1f)){
          Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp,22.dp,22.dp,22.dp)).background(panel).padding(16.dp)){
           Row(Modifier.clickable{open=!open},verticalAlignment=Alignment.CenterVertically){
            Orb(30.dp);Spacer(Modifier.width(8.dp));Text("P R O C E S S",color=Gold,fontSize=13.sp,fontWeight=FontWeight.Bold)
            Spacer(Modifier.width(8.dp));Text(if(open)"v" else ">",color=Gold,fontSize=16.sp,fontWeight=FontWeight.Bold)}
           if(open){Spacer(Modifier.height(12.dp));Text(m.text,color=fg,fontSize=16.sp,lineHeight=23.sp)}
          }
          Spacer(Modifier.height(6.dp))
          Row{Text("Copy",color=Muted,fontSize=13.sp,modifier=Modifier.clickable{
            val cm=ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("zenni",m.text));Toast.makeText(ctx,"Copied",Toast.LENGTH_SHORT).show()}.padding(4.dp))
           Text("   •  L O C A L",color=Muted,fontSize=12.sp,modifier=Modifier.padding(top=5.dp))}
         }
        }
       }
      }
     }
     if(loading){Box(Modifier.fillMaxWidth().padding(14.dp)){LoadingCat(64.dp)}}
     val farUp by remember{derivedStateOf{listState.canScrollForward}}
     if(farUp){
      Box(Modifier.align(Alignment.BottomCenter).padding(bottom=10.dp).size(38.dp).clip(CircleShape).background(Panel2).border(1.dp,Gold,CircleShape).clickable{scope.launch{listState.animateScrollToItem(chat.msgs.size)}},contentAlignment=Alignment.Center){
       ArrowIcon(false,Gold)}
     }
    }
   }
   Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
    Row(Modifier.weight(1f).clip(RoundedCornerShape(30.dp)).background(panel).padding(horizontal=16.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
     Text("+",color=Gold,fontSize=26.sp,modifier=Modifier.clickable{Toast.makeText(ctx,"Attach comes with the file layer",Toast.LENGTH_SHORT).show()}.padding(end=12.dp))
     BasicTextField(input,{input=it},Modifier.weight(1f).heightIn(min=28.dp,max=120.dp),textStyle=TextStyle(color=fg,fontSize=17.sp),decorationBox={if(input.isEmpty())Text("Message Zenni",color=Muted,fontSize=17.sp);it()})
     ArrowIcon(true,if(input.isBlank())Muted else Gold,Modifier.clickable{send()}.padding(start=10.dp))
    }
   }
  }
 }
 if(showSettings){
  ModalBottomSheet(onDismissRequest={showSettings=false},containerColor=if(dark)Color(0xFF2B1C4E) else LightBg){
   Column(Modifier.fillMaxWidth().padding(24.dp)){
    Row{Text("Settings",color=Gold,fontSize=28.sp,fontFamily=FontFamily.Serif);Spacer(Modifier.weight(1f))
     Text("✕",color=fg,fontSize=20.sp,modifier=Modifier.clickable{showSettings=false})}
    Spacer(Modifier.height(22.dp)); Text("A P I   K E Y",color=Muted,fontSize=12.sp); Spacer(Modifier.height(8.dp))
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(panel).padding(16.dp)){
     BasicTextField(apiKey,{apiKey=it},Modifier.fillMaxWidth(),textStyle=TextStyle(color=fg,fontSize=16.sp),decorationBox={if(apiKey.isEmpty())Text("Paste your API key",color=Muted);it()})}
    Spacer(Modifier.height(22.dp))
    Row{Text("U S A G E",color=Muted,fontSize=12.sp);Spacer(Modifier.weight(1f));Text("Used: 0 / Left: --",color=fg)}
    Spacer(Modifier.height(18.dp))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(panel).clickable{dark=!dark}.padding(16.dp)){
     Text("A P P E A R A N C E",color=Muted,fontSize=12.sp);Spacer(Modifier.weight(1f));Text(if(dark)"☾  Dark" else "☀  Light",color=Gold)}
    Spacer(Modifier.height(20.dp))
    Text("The API is only for Deep answers. Everything else is answered locally, on your device.",color=Muted,lineHeight=22.sp)
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment=Alignment.CenterVertically){LoadingCat(52.dp);Spacer(Modifier.width(12.dp));Text("L O A D I N G",color=Muted,fontSize=12.sp)}
    Spacer(Modifier.height(16.dp))
    Text("Chats saving permanently is the next layer. The API key above is not saved yet.",color=Muted,lineHeight=22.sp)
    Spacer(Modifier.height(28.dp))
   }
  }
 }
}

@Composable fun ArrowIcon(up:Boolean,color:Color,modifier:Modifier=Modifier){
 Canvas(modifier.size(24.dp)){
  val w=size.width; val h=size.height; val sw=w*.13f
  if(up){
   drawLine(color,Offset(w/2,h*.88f),Offset(w/2,h*.18f),sw,StrokeCap.Round)
   drawLine(color,Offset(w/2,h*.12f),Offset(w*.18f,h*.44f),sw,StrokeCap.Round)
   drawLine(color,Offset(w/2,h*.12f),Offset(w*.82f,h*.44f),sw,StrokeCap.Round)
  } else {
   drawLine(color,Offset(w/2,h*.12f),Offset(w/2,h*.82f),sw,StrokeCap.Round)
   drawLine(color,Offset(w/2,h*.88f),Offset(w*.18f,h*.56f),sw,StrokeCap.Round)
   drawLine(color,Offset(w/2,h*.88f),Offset(w*.82f,h*.56f),sw,StrokeCap.Round)
  }
 }
}
@Composable fun IconText(t:String,c:Color,onClick:()->Unit){
 Text(t,color=c,fontSize=25.sp,modifier=Modifier.clip(CircleShape).clickable{onClick()}.padding(9.dp))
}

@Composable fun ChatRow(c:Chat,active:Boolean,fg:Color,onClick:()->Unit){
 var menu by remember{mutableStateOf(false)}; var rename by remember{mutableStateOf(false)}
 Box{
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
   .background(if(active)Color(0xFF2E1D57) else Color.Transparent)
   .then(if(active)Modifier.border(1.dp,Color(0xFF6D4FC2),RoundedCornerShape(16.dp)) else Modifier)
   .pointerInput(c.id){detectTapGestures(onTap={onClick()},onLongPress={menu=true})}
   .padding(14.dp)){
   Row{Text((if(c.pinned)"📌 " else "")+c.title,color=if(active)GoldLight else fg,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
    Text("Now",color=Muted,fontSize=12.sp);Text("  •••",color=Muted,modifier=Modifier.clickable{menu=true})}
   val last=c.msgs.lastOrNull()?.text
   if(last!=null)Text(last,color=Muted,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(top=4.dp))
  }
  DropdownMenu(menu,{menu=false}){
   DropdownMenuItem({Text("Rename")},{menu=false;rename=true})
   DropdownMenuItem({Text(if(c.pinned)"Unpin" else "Pin")},{c.pinned=!c.pinned;menu=false})
   DropdownMenuItem({Text("Archive")},{c.archived=true;menu=false})
  }
 }
 if(rename){
  var name by remember{mutableStateOf(c.title)}
  AlertDialog(onDismissRequest={rename=false},title={Text("Rename chat")},
   text={OutlinedTextField(name,{name=it},singleLine=true)},
   confirmButton={TextButton({if(name.isNotBlank())c.title=name;rename=false}){Text("Save")}},
   dismissButton={TextButton({rename=false}){Text("Cancel")}})
 }
}
