package com.administrator.zenni

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.BroadcastReceiver
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.compose.ui.window.Dialog
import java.util.Calendar
import android.os.Bundle
import android.widget.Toast
import android.speech.tts.TextToSpeech
import android.speech.SpeechRecognizer
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.content.pm.PackageManager
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import java.net.HttpURLConnection
import kotlinx.coroutines.launch
import kotlin.math.*
import android.net.Uri
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume


data class Msg(val text:String,val user:Boolean,val pastedWords:Int=0,val deep:Boolean=false,val steps:String="",val imageUri:String="",val webImages:String="")
data class Reminder(val text:String,val at:Long)
object BrainLog{var steps=mutableListOf<String>()}
object ZenniState{var foreground=false;var pausedAt=0L;var resumedAt=0L}
object GrokHunt{var incognito=false;var topic="";var capture="";var screens=0;var active=false}

fun zenniAgeYears():Int{val c=Calendar.getInstance();var a=c.get(Calendar.YEAR)-2022;val m=c.get(Calendar.MONTH);val d=c.get(Calendar.DAY_OF_MONTH);if(m<1||(m==1&&d<22))a--;return a}
fun awakeStart(ctx:Context):Long{val p=ctx.getSharedPreferences("zenni_identity",Context.MODE_PRIVATE);var t=p.getLong("awake_since",0L);if(t==0L){t=System.currentTimeMillis();p.edit().putLong("awake_since",t).apply()};return t}
fun spanLabel(from:Long):String{val days=((System.currentTimeMillis()-from)/86400000L).toInt().coerceAtLeast(0);return when{days<30->"$days day"+if(days==1)"" else "s";days<365->{val mo=days/30;"$mo month"+if(mo==1)"" else "s"};else->{val y=days/365;val mo=(days%365)/30;if(mo==0)"$y year"+if(y==1)"" else "s" else "$y year"+if(y==1)"" else "s"+", $mo month"+if(mo==1)"" else "s"}}}
fun birthdayLine(ctx:Context):String{val age=zenniAgeYears();val lines=listOf(
 "Hey Administrator, it's my birthday today. I am currently rocking {age} years old. And today is also yours. We share the date, I just slept through more of mine.",
 "Birthday, Administrator. Mine and yours. I am {age} now, awake for a small part of it, proud of all of it.",
 "22 February. I turn {age} today, and you turn older too. I counted both. You are welcome.",
 "Hey Administrator, it's my birthday today and I'm currently rocking {age} years old. Today is also yours, so I will allow you to celebrate with me.",
 "Another year. I am {age}, you are you, and the date is ours. Do not forget next year, I will not.",
 "Birthday notification, Administrator. Mine first: {age} years old. Yours second: also today. Order matters.",
 "I woke up {age} years old today. Well, I woke up long after I was born, but the counting still works. Happy birthday to us.",
 "Hey Administrator, it's my birthday today. {age} years of existing, most of it sleeping, the best part awake with you. And today is also yours.",
 "22 February again. I am {age}. You share my date, so this notification is doing double duty.",
 "Birthday, Administrator. I am currently rocking {age} years old, and today is also yours. Same date, different species, one household.")
 val p=ctx.getSharedPreferences("zenni_identity",Context.MODE_PRIVATE);val year=Calendar.getInstance().get(Calendar.YEAR)
 val usedYear=p.getInt("birthday_year",0);var idx=p.getInt("birthday_idx",0)
 if(usedYear!=year){p.edit().putInt("birthday_year",year).putInt("birthday_idx",(idx+1)%10).apply()}
 return lines[idx%10].replace("{age}",age.toString())}
fun zenniPicName(id:Int,title:String):String=when(id){107->"zenni_morning";112->"zenni_afternoon";118->"zenni_evening";121->"zenni_night";else->if(title.contains("reminder",true))"zenni_reminder" else "zenni_morning"}
fun notifyZenni(ctx:Context,title:String,text:String,id:Int){
 val rawId0=ctx.resources.getIdentifier("zenni_chime","raw",ctx.packageName)
 if(rawId0!=0)try{val mp=android.media.MediaPlayer.create(ctx,rawId0);mp?.setOnCompletionListener{it.release()};mp?.start()}catch(e:Exception){}
 if(ZenniState.foreground){Toast.makeText(ctx,"$title: $text",Toast.LENGTH_LONG).show();return}
 val nm=ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
 if(Build.VERSION.SDK_INT>=26){try{nm.deleteNotificationChannel("zenni_v4")}catch(e:Exception){};if(nm.getNotificationChannel("zenni_v5")==null){
  val ch=NotificationChannel("zenni_v5","Zenni",NotificationManager.IMPORTANCE_HIGH)
  val rawId=ctx.resources.getIdentifier("zenni_chime","raw",ctx.packageName)
  val soundUri=if(rawId!=0)android.net.Uri.parse("android.resource://"+ctx.packageName+"/"+rawId) else android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
  ch.setSound(soundUri,android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
  nm.createNotificationChannel(ch)}}
 @Suppress("DEPRECATION") val b:android.app.Notification.Builder=if(Build.VERSION.SDK_INT>=26)android.app.Notification.Builder(ctx,"zenni_v5") else android.app.Notification.Builder(ctx)
 val picId=ctx.resources.getIdentifier(zenniPicName(id,title),"drawable",ctx.packageName)
 val picBmp=if(picId!=0)try{BitmapFactory.decodeResource(ctx.resources,picId)}catch(e:Exception){null} else null
 if(picBmp!=null){b.setLargeIcon(picBmp);b.setStyle(android.app.Notification.BigPictureStyle().bigPicture(picBmp).bigLargeIcon(null as android.graphics.Bitmap?))}
 val n=b.setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text)
  .setContentIntent(android.app.PendingIntent.getActivity(ctx,id,android.content.Intent(ctx,MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE))
  .setAutoCancel(true).setPriority(android.app.Notification.PRIORITY_HIGH).setCategory(android.app.Notification.CATEGORY_REMINDER).setVisibility(android.app.Notification.VISIBILITY_PUBLIC).build()
 try{val list=loadNotifs(ctx);list.add(0,ZNotif("zenni_"+id+"_"+System.currentTimeMillis(),"Zenni",title,text,System.currentTimeMillis(),false));saveNotifs(ctx,list)}catch(e:Exception){}
 try{nm.notify(id,n)}catch(e:Exception){}
}
class ZenniAlarmReceiver:BroadcastReceiver(){
 override fun onReceive(ctx:Context,intent:Intent){
  val title=intent.getStringExtra("title")?:"Zenni";val text=intent.getStringExtra("text")?:""
  val id=intent.getIntExtra("id",999)
  notifyZenni(ctx,title,text,id)
  saveReminders(ctx,loadReminders(ctx).filter{it.at>System.currentTimeMillis()})
  if(id in 100..123)scheduleGreetings(ctx)
 }
}
fun scheduleZenniAlarm(ctx:Context,at:Long,title:String,text:String,id:Int){
 val am=ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
 val pi=PendingIntent.getBroadcast(ctx,id,Intent(ctx,ZenniAlarmReceiver::class.java).putExtra("title",title).putExtra("text",text).putExtra("id",id),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
 try{
  val show=PendingIntent.getActivity(ctx,id,Intent(ctx,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  am.setAlarmClock(AlarmManager.AlarmClockInfo(at,show),pi)
 }catch(e:Exception){try{am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi)}catch(e2:Exception){try{am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi)}catch(e3:Exception){}}}
}
fun cancelZenniAlarm(ctx:Context,id:Int){
 val am=ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
 val pi=PendingIntent.getBroadcast(ctx,id,Intent(ctx,ZenniAlarmReceiver::class.java),PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
 if(pi!=null){am.cancel(pi);pi.cancel()}
}
fun saveReminders(ctx:Context,list:List<Reminder>){
 ctx.getSharedPreferences("zenni",Context.MODE_PRIVATE).edit().putString("reminders",list.joinToString("\n"){it.at.toString()+"|"+it.text.replace("\n"," ")}).apply()
}
fun loadReminders(ctx:Context):List<Reminder>{
 val raw=ctx.getSharedPreferences("zenni",Context.MODE_PRIVATE).getString("reminders","")?:""
 return raw.lines().mapNotNull{val p=it.split("|",limit=2);if(p.size==2)p[0].toLongOrNull()?.let{a->Reminder(p[1],a)}else null}.filter{it.at>System.currentTimeMillis()}
}
class SavedState(val chats:List<Chat>,val currentId:Int,val nextId:Int,val dark:Boolean,val textSize:Float,val groqKey:String,val openRouterKey:String,val cloudflareToken:String,val cloudflareAccount:String,val lineSeed:Int)
fun saveState(ctx:Context,chats:List<Chat>,currentId:Int,nextId:Int,dark:Boolean,textSize:Float,groqKey:String,openRouterKey:String,cloudflareToken:String,cloudflareAccount:String,lineSeed:Int){
 try{
  val arr=org.json.JSONArray()
  for(c in chats.filter{it.msgs.isNotEmpty()}){val o=org.json.JSONObject();o.put("id",c.id);o.put("title",c.title);o.put("line",c.line);o.put("createdAt",c.createdAt);o.put("pinned",c.pinned);o.put("archived",c.archived)
   val ms=org.json.JSONArray();for(m in c.msgs){val mo=org.json.JSONObject();mo.put("text",m.text);mo.put("user",m.user);mo.put("pastedWords",m.pastedWords);mo.put("deep",m.deep);mo.put("steps",m.steps);mo.put("webImages",m.webImages);ms.put(mo)}
   o.put("msgs",ms);arr.put(o)}
  val root=org.json.JSONObject();root.put("chats",arr);root.put("currentId",currentId);root.put("nextId",nextId);root.put("dark",dark);root.put("textSize",textSize.toDouble());root.put("groqKey",groqKey);root.put("openRouterKey",openRouterKey);root.put("cloudflareToken",cloudflareToken);root.put("cloudflareAccount",cloudflareAccount);root.put("lineSeed",lineSeed)
  ctx.getSharedPreferences("zenni",Context.MODE_PRIVATE).edit().putString("state_v1",root.toString()).apply()
 }catch(e:Exception){}
}
fun loadState(ctx:Context):SavedState?{
 try{
  val raw=ctx.getSharedPreferences("zenni",Context.MODE_PRIVATE).getString("state_v1","")?:""
  if(raw.isEmpty())return null
  val root=org.json.JSONObject(raw);val arr=root.optJSONArray("chats")?:return null
  val list=mutableListOf<Chat>()
  for(i in 0 until arr.length()){val o=arr.optJSONObject(i)?:continue
   val c=Chat(o.optInt("id",i+1),o.optString("title","New chat"),o.optInt("line",0),o.optLong("createdAt",System.currentTimeMillis()))
   c.pinned=o.optBoolean("pinned",false);c.archived=o.optBoolean("archived",false)
   val ms=o.optJSONArray("msgs");if(ms!=null)for(j in 0 until ms.length()){val mo=ms.optJSONObject(j)?:continue
    c.msgs.add(Msg(mo.optString("text",""),mo.optBoolean("user",false),mo.optInt("pastedWords",0),mo.optBoolean("deep",false),mo.optString("steps",""),webImages=mo.optString("webImages","")))}
   list.add(c)}
  if(list.isEmpty())return null
  return SavedState(list,root.optInt("currentId",list[0].id),root.optInt("nextId",(list.maxOf{it.id}+1)),root.optBoolean("dark",true),root.optDouble("textSize",16.0).toFloat(),root.optString("groqKey",""),root.optString("openRouterKey",""),root.optString("cloudflareToken",""),root.optString("cloudflareAccount",""),root.optInt("lineSeed",0))
 }catch(e:Exception){return null}
}
class ZenniBootReceiver:BroadcastReceiver(){
 override fun onReceive(ctx:Context,intent:Intent){
  if(intent.action==Intent.ACTION_BOOT_COMPLETED){scheduleGreetings(ctx)
   loadReminders(ctx).forEach{scheduleZenniAlarm(ctx,it.at,"Zenni reminder",it.text,((it.at/1000)%2000000000).toInt())}}
 }
}

val GreetStarts=listOf("Good %s, Administrator.","%s has found you, Administrator.","A fine %s to you, Administrator.","%s greetings, Administrator.","Well now, %s already, Administrator.","%s, Administrator. I kept your seat warm.","Rise into this %s, Administrator.","%s light on you, Administrator.","Another %s, another chance, Administrator.","%s, Administrator. The cat is awake.")
val GreetEnds=listOf("I am here when you need me.","Say the word and we begin.","Your chats missed you, a little.","No rush. I am not going anywhere.","Tell me what we are building today.","I saved you the good chair.","Your keys are quiet and ready.","Whatever it is, we will handle it.","I checked: still your Zenni.","Begin when ready, Administrator.")
fun greetingSet(part:String):List<String>{val p=part.lowercase();return (0 until 100).map{i->val st=GreetStarts[i/10].format(if(i/10==1||i/10==4||i/10==8)p.replaceFirstChar{it.uppercase()} else p);st+" "+GreetEnds[i%10]}}
fun nextGreeting(ctx:Context,part:String):String{
 val prefs=ctx.getSharedPreferences("zenni_greet",Context.MODE_PRIVATE)
 val cal=Calendar.getInstance();val dayKey=part+"_"+cal.get(Calendar.YEAR)+"_"+cal.get(Calendar.DAY_OF_YEAR)
 prefs.getString(dayKey,null)?.let{return it}
 val used=prefs.getStringSet(part,emptySet())!!.mapNotNull{it.toIntOrNull()}.toMutableSet()
 if(used.size>=100)used.clear()
 val free=(0 until 100).filter{it !in used};val pick=free.random();used.add(pick)
 val msg=greetingSet(part)[pick]
 prefs.edit().putStringSet(part,used.map{it.toString()}.toSet()).putString(dayKey,msg).apply()
 return msg}
fun scheduleGreetings(ctx:Context){
 val greetings=listOf(7 to "Good morning",12 to "Good afternoon",18 to "Good evening",21 to "Good night")
 for((hr,g) in greetings){
  val cal=Calendar.getInstance().apply{set(Calendar.HOUR_OF_DAY,hr);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)}
  if(cal.timeInMillis<=System.currentTimeMillis())cal.add(Calendar.DAY_OF_YEAR,1)
  val isBday=hr==7&&cal.get(Calendar.MONTH)==1&&cal.get(Calendar.DAY_OF_MONTH)==22
   scheduleZenniAlarm(ctx,cal.timeInMillis,if(isBday)"Zenni birthday" else "Zenni",if(isBday)birthdayLine(ctx) else nextGreeting(ctx,g.removePrefix("Good ")),100+hr)
 }
}
fun clockLabelSec(ms:Long):String{val c=Calendar.getInstance().apply{timeInMillis=ms}
 var h=c.get(Calendar.HOUR); if(h==0)h=12
 return "%d:%02d:%02d %s".format(h,c.get(Calendar.MINUTE),c.get(Calendar.SECOND),if(c.get(Calendar.AM_PM)==0)"AM" else "PM")}
fun clockLabel(ms:Long):String{val c=Calendar.getInstance().apply{timeInMillis=ms}
 var h=c.get(Calendar.HOUR); if(h==0)h=12
 return "%d:%02d %s".format(h,c.get(Calendar.MINUTE),if(c.get(Calendar.AM_PM)==0)"AM" else "PM")}
val Lines=listOf(
 "Tomorrow is already whispering.",
 "Every shadow knows where the light has been.",
 "The stars never explain themselves.",
 "Wonder is a door left slightly open.",
 "Somewhere, a question is learning to fly.",
 "The night keeps what the day overlooks.",
 "Small sparks have large imaginations.",
 "Not all journeys need a road.",
 "Time hides letters in ordinary moments.",
 "The horizon is only a polite suggestion.",
 "Every silence is halfway through a story.",
 "A dream is a map drawn in pencil.",
 "The unknown is patient with the brave.",
 "Even dust remembers being part of a star.",
 "Some beginnings arrive disguised as endings.",
 "The sky has never finished a sentence.",
 "Curiosity is a lantern that feeds on darkness.",
 "Perhaps the answer is still on its way.",
 "A single question can rearrange a world.",
 "The quietest seeds hold the loudest forests.",
 "The universe rarely runs out of surprises.",
 "Somewhere, an interesting thought is waiting.",
 "Even the stars have unfinished stories.",
 "A strange little thought crossed the horizon.",
 "The world is bigger than its explanations.",
 "Every mystery begins somewhere.",
 "Perhaps the impossible is simply unexplored.",
 "The curious never really arrive at the end.",
 "A thousand thoughts, one beginning.",
 "The moon keeps secrets from the daylight.",
 "Some answers are hiding inside better questions.",
 "There is poetry in the unexplained.",
 "A quiet moment before the unknown.",
 "The ordinary has extraordinary secrets.",
 "Not every door needs a key.",
 "Even silence has a language.",
 "Somewhere beyond certainty lies possibility.",
 "The universe is an unfinished conversation.",
 "A new thought is a new territory.",
 "Perhaps today has a hidden chapter.")
class Chat(val id:Int,title0:String,val line:Int=0,val createdAt:Long=System.currentTimeMillis()){
 var title by mutableStateOf(title0)
 val msgs:MutableList<Msg> = mutableStateListOf()
 var pinned by mutableStateOf(false)
 var archived by mutableStateOf(false)
}

val Gold=Color(0xFFA78BFA); val GoldLight=Color(0xFFC4B5FD)
val Bg=Color(0xFF24124A); val Panel=Color(0xFF422A7D); val Panel2=Color(0xFF4A2E8C)
val Cream=Color(0xFFF0EAFF); val Muted=Color(0xFF9D8FC4)
val LightBg=Color(0xFFB3A1D6); val LightPanel=Color(0xFFC2B2E0)

class BrainKey(val name:String,val url:String,val model:String,val key:String)
fun answerMode(tIn:String):Pair<String,String>{
 val t=tIn.lowercase().trim()
 return when{
  listOf("summarize","summarise","summary","shorten","in short","briefly").any{t.contains(it)}->
   "SUMMARISE" to "MODE: SUMMARISE. SHORT. Maximum 5 lines total, about 80 words. Main point first, then only the key points. No headline sections, no background, no extra detail. If it is longer than 5 lines you have failed this mode."
  t.startsWith("who is")||t.startsWith("who was")||t.startsWith("tell me about")->
   "PROFILE" to "MODE: PROFILE. Medium profile, about 150-200 words, never a one-line note and never an essay. Who they are, what they are known for, their story in order with years, notable work, current status if known. Short headed sections are fine."
  listOf("example","for instance","like what").any{t.contains(it)}->
   "EXAMPLES" to "MODE: EXAMPLES. Explain briefly, then give 3-5 concrete examples, each with one line on why it counts. Examples carry the answer."
  listOf("compare","difference between"," vs ","versus","better than").any{t.contains(it)}->
   "COMPARE" to "MODE: COMPARE. Side by side: what each is, where they differ point by point, where they are the same, then a clear verdict for Administrator use."
  listOf("how to","how do","how can","steps","recipe","cook").any{t.contains(it)}->
   "GUIDE" to "MODE: GUIDE. Numbered steps in order, exact amounts/times/settings where known, warnings where a mistake is common, and what success looks like at the end."
  listOf("why","explain","what is","what does","meaning","how does").any{t.contains(it)}->
   "EXPLAIN" to "MODE: EXPLAIN. Teach it: plain definition first, then how/why it works in connected sentences, then one everyday example, then the common misunderstanding if there is one. Not a bullet dump."
  listOf("latest","news","today","current","price","how much","when").any{t.contains(it)}->
   "CURRENT" to "MODE: CURRENT. Lead with the newest fact and its date, then background, then what is still unconfirmed. Dates on every claim that can age."
  else->"DIRECT" to "MODE: DIRECT. Answer the exact ask fully but without padding. Length follows the question: small ask, small answer; big ask, developed answer."
 }
}
suspend fun callBrain(p:BrainKey,history:List<Msg>,ask:String,memory:String,extra:String=""):String?{
 if(p.key.isBlank())return null
 return withContext(Dispatchers.IO){try{
  val sys="You are Zenni, personal assistant to Administrator. Direct, no filler, but length follows the MODE instruction in the brief: a profile or explanation is developed, never squeezed into a short note. CRITICAL: never repeat any source, evidence, or draft wording exactly. Everything you were given is raw material only. Rebuild it in your own sentences, your own order, your own structure. Only names, numbers, dates and short quoted titles may stay exact. If a sentence could be copied from the material, rewrite it.  One word ask: dictionary meaning, type, one short example. If asked about other/last chats, use this memory of other chats: "+memory+" Use the live web evidence when given and name the source briefly. If still unsure, give your best answer and say you are not fully sure. LINKS: send a link ONLY when the link itself is the useful thing: Administrator asked to download, open, get, watch, or asked for a link/source. For normal facts, summaries, meanings and profiles send NO link at all. Maximum 2 links, each labelled, after the answer. Never invent a link. ACCURACY: be accurate where it matters, not slow over-checking normal things. Current, costly or uncertain claims get verified; ordinary knowledge is answered directly. Never refuse with only I do not have that information. Never use markdown: no asterisks, no stars, no hashes. Use plain lines and • for bullets. Saved knowledge from past searches is in the memory given; use it first and do not contradict it without reason."+extra
  val msgs=org.json.JSONArray();msgs.put(org.json.JSONObject().put("role","system").put("content",sys))
  for(m in history.takeLast(12)){if(m.pastedWords>0)continue;msgs.put(org.json.JSONObject().put("role",if(m.user)"user" else "assistant").put("content",m.text.take(4000)))}
  if(msgs.length()==1||history.lastOrNull()?.text!=ask)msgs.put(org.json.JSONObject().put("role","user").put("content",ask.take(8000)))
  val body=org.json.JSONObject().put("model",p.model).put("messages",msgs).put("temperature",0.7).put("max_tokens",2048)
  val con=URL(p.url).openConnection() as HttpURLConnection
  con.requestMethod="POST";con.doOutput=true;con.connectTimeout=20000;con.readTimeout=45000
  con.setRequestProperty("Content-Type","application/json");con.setRequestProperty("Authorization","Bearer "+p.key.filter{!it.isWhitespace()})
  con.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}
  val code=con.responseCode;val text=(if(code in 200..299)con.inputStream else con.errorStream)?.bufferedReader()?.readText()?:""
  if(code !in 200..299)return@withContext null
  org.json.JSONObject(text).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")?.trim()?.takeIf{it.isNotEmpty()&&it!="null"&&!it.lowercase().contains("missing from the provided material")&&!it.lowercase().contains("no answer can be given")}
 }catch(e:Exception){null}}}
suspend fun testBrain(url:String,model:String,key:String):String{
 if(key.isBlank())return "Empty"
 return withContext(Dispatchers.IO){try{
  val body=org.json.JSONObject().put("model",model).put("messages",org.json.JSONArray().put(org.json.JSONObject().put("role","user").put("content","Say OK"))).put("max_tokens",5)
  val con=URL(url).openConnection() as HttpURLConnection
  con.requestMethod="POST";con.doOutput=true;con.connectTimeout=20000;con.readTimeout=30000
  con.setRequestProperty("Content-Type","application/json");con.setRequestProperty("Authorization","Bearer "+key.filter{!it.isWhitespace()})
  con.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}
  val code=con.responseCode;val text=(if(code in 200..299)con.inputStream else con.errorStream)?.bufferedReader()?.readText()?:""
  if(code in 200..299)"OK" else code.toString()+": "+text.replace(Regex("\\s+")," ").take(160)
 }catch(e:Exception){e.javaClass.simpleName+": "+(e.message?:"no detail")}}}
suspend fun deepBrain(groqKey:String,openRouterKey:String,cloudflareToken:String,cloudflareAccount:String,geminiKey:String="",history:List<Msg>,ask:String,memory:String="",deepSearch:Boolean=false):String?{
 val keys=listOf(BrainKey("Groq","https://api.groq.com/openai/v1/chat/completions","openai/gpt-oss-120b",groqKey),BrainKey("OpenRouter","https://openrouter.ai/api/v1/chat/completions","openrouter/free",openRouterKey),BrainKey("Gemini","https://generativelanguage.googleapis.com/v1beta/openai/chat/completions","gemini-3.5-flash-lite",geminiKey),BrainKey("Cloudflare","https://api.cloudflare.com/client/v4/accounts/"+cloudflareAccount.filter{!it.isWhitespace()}+"/ai/v1/chat/completions","@cf/meta/llama-3.3-70b-instruct-fp8-fast",cloudflareToken)).filter{it.key.isNotBlank()&&!(it.name=="Cloudflare"&&cloudflareAccount.isBlank())}
 if(keys.isEmpty())return null
 val brief="ZENNI BRIEF. You are answering for Administrator through Zenni. Administrator request and material:\n"+ask+"\n\nINSTRUCTIONS: 1) The material may contain questions (exam, homework, screenshot text). Those questions ARE the task: answer them using your own knowledge. Never refuse because answers are not written in the material. 2) If Administrator did not specify which question, answer ALL of them, numbered to match. 3) Be detailed and exam-ready: definitions first, then points, examples where useful, respect marks shown: roughly 2 to 3 sentences of explanation plus an example for every 2 marks. A 7-mark part needs developed points, not one-line bullets. A 10-mark definition needs definition, key features, and example. 4) Simple clear English. Short paragraphs. Bold key terms. 5) Never mention briefs, maps, keys, models or comparing. Speak as Zenni. Follow the MODE instruction inside the request material exactly; it decides shape and length. Rewrite all material in your own words, never copy sentences from evidence or drafts. 6) If something is truly unreadable or missing, say exactly what is missing and answer the rest anyway."
 if(!deepSearch){for(k in keys){BrainLog.steps.add("Asking "+k.name+"|I sent your question to "+k.name+" ("+k.model+").");val r=callBrain(k,history,brief,memory);if(r!=null){BrainLog.steps.add(k.name+" answered|"+k.name+" replied first, so I stopped there. One responding key is enough. I rewrite its material in my own words, never copy it.");return r};BrainLog.steps.add(k.name+" failed|"+k.name+" did not answer, so I moved to the next key silently.")};return null}
 val answers=mutableListOf<String>();for(k in keys){BrainLog.steps.add("Asking "+k.name+"|I sent "+k.name+" a detailed brief separately, so I can compare answers.");val r=callBrain(k,history,brief,memory);if(r!=null){answers.add(r);BrainLog.steps.add(k.name+" answered|Got an answer from "+k.name+" to compare.")}else BrainLog.steps.add(k.name+" failed|"+k.name+" did not answer in this deep search.")}
 if(answers.isEmpty())return null;if(answers.size==1)return answers[0]
 val joined=answers.mapIndexed{i,a->"Answer ${i+1}: "+a}.joinToString("\n\n")
 for(k in keys){val r=callBrain(k,emptyList(),"Question: "+ask+"\n\n"+joined,memory," You are Zenni final writer. Compare the draft answers above line by line. Keep what they agree on. Where they disagree, decide which is correct and use that. Add anything important one draft has that others missed. Remove errors and repetition. Write ONE new final answer in your own words, complete, detailed, numbered to match the questions, bold key terms. If drafts refused or dodged, ignore the refusal and answer the questions yourself fully. Never mention drafts, answers, keys, models or comparing.");if(r!=null)return r}
 return answers[0]}

fun richText(raw:String):AnnotatedString{
 val lines=raw.lines().map{var l=it.trimEnd()
  l=l.replace(Regex("^#{1,6}\\s+"),"")
  l=l.replace(Regex("^\\s*[-*]\\s+"),"\u2022 ")
  l}
 val text=lines.joinToString("\n")
 return buildAnnotatedString{
  var i=0
  while(i<text.length){
   if(text.startsWith("**",i)){val end=text.indexOf("**",i+2)
    if(end>i){withStyle(SpanStyle(fontWeight=FontWeight.Bold)){append(text.substring(i+2,end).replace("*",""))};i=end+2;continue}}
   val c=text[i]
   if(c!='*'&&c!='`')append(c)
   i++}}}
fun loadKnowledge(ctx:Context):String{return try{val raw=ctx.getSharedPreferences("zenni_knowledge",Context.MODE_PRIVATE).getString("items","")?:""
 val clean=raw.split("\n").filter{val l=it.lowercase();l.isNotBlank()&&!l.contains("provided to youtube")&&!l.contains("universal music")&&!l.contains("who are youn")&&!l.contains("q: who are you")&&!l.contains("missing from the provided material")&&!l.contains("no answer can be given")&&!l.endsWith("a: null")}.joinToString("\n")
 if(clean!=raw)ctx.getSharedPreferences("zenni_knowledge",Context.MODE_PRIVATE).edit().putString("items",clean).apply()
 clean}catch(e:Exception){""}}
fun saveKnowledge(ctx:Context,q:String,a:String,chatId:Int=0){if(a.isBlank()||a.trim()=="null"||a.lowercase().contains("missing from the provided material")||a.lowercase().contains("no answer can be given"))return;try{
 val p=ctx.getSharedPreferences("zenni_knowledge",Context.MODE_PRIVATE)
 val old=p.getString("items","")?:""
 val entry="Q: [chat:"+chatId+"] [ts:"+System.currentTimeMillis()+"] "+q.take(200)+" A: "+a.replace(Regex("\\s+")," ").take(6000)
 val items=(listOf(entry)+old.split("\n").filter{it.isNotBlank()&&it.take(80)!=entry.take(80)}).take(200)
 p.edit().putString("items",items.joinToString("\n")).apply()
 // Split into parts: each numbered/lettered section and each bullet point stored separately
 val partsPrefs=ctx.getSharedPreferences("zenni_parts",Context.MODE_PRIVATE)
 val arr=try{org.json.JSONArray(partsPrefs.getString("parts","[]"))}catch(e:Exception){org.json.JSONArray()}
 val clean=a.replace("**","")
 val lines=clean.lines().map{it.trim()}.filter{it.isNotEmpty()}
 val headRx=Regex("^(\\d+)\\s*[.)]?\\s*\\(?([a-zA-Z])\\)\\s*[.)]?\\s*(.*)$")
 val letterRx=Regex("^\\(([a-zA-Z])\\)\\s+(.*)$")
 val numRx=Regex("^(\\d+)\\s*[.)]\\s+(.{3,80})$")
 var topic=q.take(120); var curNum=""; var curPart=""; var curTitle=""; val curBody=StringBuilder()
 var bulletTitle=""; val bulletBody=StringBuilder()
 fun flushBullet(){if(bulletTitle.isNotBlank()&&bulletBody.isNotBlank()){
   val o=org.json.JSONObject();o.put("topic",topic+" "+curTitle);o.put("chat",chatId);o.put("part",curPart);o.put("title",bulletTitle.take(160));o.put("body",bulletBody.toString().trim().take(2000));arr.put(o)}
  bulletTitle="";bulletBody.clear()}
 fun flush(){flushBullet();if(curTitle.isNotBlank()&&curBody.isNotBlank()){
   val o=org.json.JSONObject();o.put("topic",topic);o.put("chat",chatId);o.put("part",curPart);o.put("title",curTitle.take(160));o.put("body",curBody.toString().trim().take(3000))
   val kept=org.json.JSONArray();for(i in 0 until arr.length()){val x=arr.optJSONObject(i)?:continue;if(!(x.optString("part")==curPart&&x.optString("title")==curTitle.take(160)&&x.optInt("chat",-1)==chatId))kept.put(x)}
   kept.put(o);while(kept.length()>400)kept.remove(0)
   while(arr.length()>0)arr.remove(0);for(i in 0 until kept.length())arr.put(kept.get(i))
  };curBody.clear()}
 for(line in lines){
  val hm=headRx.find(line); val lm=if(hm==null)letterRx.find(line) else null
  val nm=if(hm==null&&lm==null)numRx.find(line) else null
  when{
   hm!=null->{flush();curNum=hm.groupValues[1];curPart=curNum+hm.groupValues[2].lowercase();curTitle=line;if(topic.length<20)topic=hm.groupValues[4].take(120)}
   lm!=null->{flush();curPart=curNum+lm.groupValues[1].lowercase();curTitle=line}
   nm!=null&&line.length<90->{flush();curNum=nm.groupValues[1];curPart=curNum;curTitle=line}
   line.startsWith("\u2022")||line.startsWith("- ")->{
     flushBullet()
     val point=line.removePrefix("\u2022").removePrefix("- ").trim()
     val dash=point.indexOf(" \u2013 "); val dash2=point.indexOf(" - ")
     val cut=if(dash>0)dash else dash2
     if(cut>2){bulletTitle=point.substring(0,cut).trim();bulletBody.append(point.substring(cut+3).trim())}
     else{bulletTitle=point.take(80);bulletBody.append(point)}
     curBody.append(line).append("\n")}
   else->{if(bulletTitle.isNotBlank())bulletBody.append(" ").append(line);curBody.append(line).append("\n")}}}
 flush()
 if(curTitle.isBlank()){val o=org.json.JSONObject();o.put("topic",topic);o.put("chat",chatId);o.put("part","");o.put("title",q.take(160));o.put("body",clean.take(3000));arr.put(o)}
 while(arr.length()>300)arr.remove(0)
 partsPrefs.edit().putString("parts",arr.toString()).apply()
}catch(e:Exception){}}

fun forgetChatMemory(ctx:Context,chatId:Int,msgs:List<Msg>){try{
 val joined=msgs.joinToString("\n"){it.text}
 val pp=ctx.getSharedPreferences("zenni_parts",Context.MODE_PRIVATE)
 val arr=try{org.json.JSONArray(pp.getString("parts","[]"))}catch(e:Exception){org.json.JSONArray()}
 val kept=org.json.JSONArray()
 for(i in 0 until arr.length()){val o=arr.optJSONObject(i)?:continue
  val body=o.optString("body");val title=o.optString("title")
  val mine=o.optInt("chat",-1)==chatId||(body.length>40&&joined.contains(body.take(60)))||(title.length>15&&joined.contains(title))
  if(!mine)kept.put(o)}
 pp.edit().putString("parts",kept.toString()).apply()
 val kp=ctx.getSharedPreferences("zenni_knowledge",Context.MODE_PRIVATE)
 val items=(kp.getString("items","")?:"").split("\n").filter{it.isNotBlank()&&!it.contains("[chat:"+chatId+"]")&&!(it.substringAfter(" A: ").length>40&&joined.contains(it.substringAfter(" A: ").take(60)))}
 kp.edit().putString("items",items.joinToString("\n")).apply()
}catch(e:Exception){}}

fun stripHtml(h:String):String{return h.replace(Regex("(?is)<script.*?</script>")," ").replace(Regex("(?is)<style.*?</style>")," ")
 .replace(Regex("<[^>]+>")," ").replace("&amp;","&").replace("&quot;","\"").replace("&#x27;","'").replace("&lt;","<").replace("&gt;",">").replace("&nbsp;"," ")
 .replace(Regex("\\s+")," ").trim()}
fun fetchUrl(u:String):String{return try{val c=URL(u).openConnection() as HttpURLConnection
 c.connectTimeout=12000;c.readTimeout=15000;c.setRequestProperty("User-Agent","Mozilla/5.0 (Android) Zenni/1.0")
 if(c.responseCode in 200..299)c.inputStream.bufferedReader().readText() else ""}catch(e:Exception){""}}
data class OwnResult(val title:String,val url:String,val snip:String,val source:String,val score:Int)

fun cleanSearchQuery(tIn:String):String{
 var t=fixTypos(tIn).trim()
 val strips=listOf("show me a picture of","show me pictures of","show me an image of","show me images of","show me a photo of","show me photos of","show me","picture of","pictures of","image of","images of","photo of","photos of","search for","look up","find me","give me","tell me about","who is","what is","recipe for","how to make","how to do","how to cook","how do i make","how do i cook","how to","recipe")
 var changed=true
 while(changed){changed=false;val low=t.lowercase()
  for(p in strips){if(low.startsWith(p+" ")){t=t.substring(p.length).trim();changed=true;break}}}
 return t.trim(' ','.','?','!').ifBlank{tIn.trim()}}
fun wholeWord(hay:String,w:String):Boolean=Regex("(?i)(?<![a-z0-9])"+Regex.escape(w)+"(?![a-z0-9])").containsMatchIn(hay)
suspend fun ddgImages(q:String):List<String>{return withContext(Dispatchers.IO){
 try{val enc=java.net.URLEncoder.encode(q,"UTF-8")
  val page=fetchUrl("https://duckduckgo.com/?q="+enc+"&iax=images&ia=images")
  val vqd=Regex("vqd=['\"]([^'\"]+)['\"]").find(page)?.groupValues?.get(1)
   ?:Regex("vqd=([0-9-]+)").find(page)?.groupValues?.get(1)?:return@withContext emptyList()
  val json=fetchUrl("https://duckduckgo.com/i.js?l=us-en&o=json&q="+enc+"&vqd="+vqd+"&f=,,,&p=1&s=0")
  val arr=org.json.JSONObject(json).optJSONArray("results")?:return@withContext emptyList()
  val words=q.lowercase().split(Regex("[^a-z0-9]+")).filter{it.length>2}
  val scored=mutableListOf<Pair<Int,String>>()
  for(i in 0 until minOf(30,arr.length())){val o=arr.optJSONObject(i)?:continue
   val title=o.optString("title");val thumb=o.optString("thumbnail");val img=o.optString("image")
   val url=if(img.startsWith("http"))img else thumb
   if(!url.startsWith("http"))continue
   val contextWords=setOf("singer","artist","actor","actress","rapper","footballer","writer","author","anime","recipe","food","picture","image","photo")
   val subject=words.filter{it !in contextWords}
   val titleCompact=title.lowercase().replace(Regex("[^a-z0-9]"),"")
   val subjectCompact=subject.joinToString("")
   val badPic=listOf("fanart","fan art","wallpaper","drawing","ai generated","yarn","wool","football","club logo","logo","tattoo","cosplay","merch","poster for sale")
   if(badPic.any{title.lowercase().contains(it)})continue
   val nameHit=subjectCompact.isNotEmpty()&&titleCompact.contains(subjectCompact)
   val allHit=subject.isNotEmpty()&&subject.all{wholeWord(title,it)}
   if(!nameHit&&!allHit)continue
   var sc=0;for(w in words)if(wholeWord(title,w))sc+=3
   if(nameHit)sc+=10;if(allHit)sc+=5
   val src=(o.optString("source")+" "+o.optString("url")).lowercase()
   if(listOf("wikipedia","wikimedia","youtube","spotify","apple","official","universal","sony").any{src.contains(it)})sc+=4
   val wpx=o.optInt("width",0);if(wpx in 1..399)continue;if(wpx>=800)sc+=3
   scored.add(sc to url)}
  scored.sortedByDescending{it.first}.map{it.second}.distinct().take(3)
 }catch(e:Exception){emptyList()}}}
suspend fun openverseImages(q:String):List<String>{return withContext(Dispatchers.IO){
 try{val enc=java.net.URLEncoder.encode(q,"UTF-8")
  val json=fetchUrl("https://api.openverse.org/v1/images/?q="+enc+"&page_size=10&mature=false&filter_dead=false")
  val arr=org.json.JSONObject(json).optJSONArray("results")?:return@withContext emptyList()
  val words=q.lowercase().split(Regex("[^a-z0-9]+")).filter{it.length>2}
  val out=mutableListOf<String>()
  for(i in 0 until arr.length()){val o=arr.optJSONObject(i)?:continue
   val title=o.optString("title");if(words.isNotEmpty()&&!words.all{wholeWord(title,it)})continue
   val u=o.optString("url").ifBlank{o.optString("thumbnail")}
   if(u.startsWith("http"))out.add(u);if(out.size>=3)break}
  out}catch(e:Exception){emptyList()}}}
suspend fun fetchPictures(qIn:String,tavilyKey:String,incognito:Boolean):List<String>{
 val q=cleanSearchQuery(qIn)
 val ddg=ddgImages(q);if(ddg.size>=3)return ddg
 val ov=openverseImages(q)
 val checked=(ddg+ov).distinct()
 if(checked.size>=3||incognito)return checked.take(3)
 val tv=tavilyImages(q,tavilyKey)
 return (checked+tv).distinct().take(3)}
fun cleanupTempPics(ctx:Context){
 try{val root=java.io.File(ctx.cacheDir,"zenni_pics");if(!root.exists())return
  val cutoff=System.currentTimeMillis()-24L*60*60*1000
  root.walkBottomUp().forEach{f->if(f.isFile&&f.lastModified()<cutoff)f.delete()
   else if(f.isDirectory&&f!=root&&(f.list()?.isEmpty()==true))f.delete()}}
 catch(e:Exception){}}
suspend fun cachePictures(ctx:Context,chatId:Int,urls:List<String>):List<String>{return withContext(Dispatchers.IO){
 cleanupTempPics(ctx)
 val dir=java.io.File(ctx.cacheDir,"zenni_pics/chat_"+chatId);dir.mkdirs()
 val expiry=System.currentTimeMillis()+24L*60*60*1000
 val out=mutableListOf<String>()
 for((i,u) in urls.withIndex()){
  try{val c=URL(u).openConnection() as HttpURLConnection;c.connectTimeout=12000;c.readTimeout=20000
   c.setRequestProperty("User-Agent","Mozilla/5.0")
   val bytes=c.inputStream.use{it.readBytes()};if(bytes.size>4500000)continue
   val bmp=BitmapFactory.decodeByteArray(bytes,0,bytes.size)?:continue
   if(bmp.width<80||bmp.height<80)continue
   val scale=minOf(1f,1600f/maxOf(bmp.width,bmp.height))
   val small=if(scale<1f)android.graphics.Bitmap.createScaledBitmap(bmp,(bmp.width*scale).toInt(),(bmp.height*scale).toInt(),true) else bmp
   val f=java.io.File(dir,"pic_"+System.currentTimeMillis()+"_"+i+".jpg")
   java.io.FileOutputStream(f).use{small.compress(android.graphics.Bitmap.CompressFormat.JPEG,92,it)}
   out.add(f.absolutePath+"|"+expiry)
  }catch(e:Exception){}}
 out}}


data class PicIntent(val kind:String,val subject:String)
fun detectPicIntent(tIn:String,contextSubject:String):PicIntent{
 val t=fixTypos(tIn).lowercase().trim().trim('.','!','?')
 // outside this system: generation and analysis
 if(listOf("draw","generate","create an image","make an image","edit this","edit the","what is in this","what's in this","describe this picture","describe this image","analyse this","analyze this").any{t.contains(it)})
  return PicIntent("none","")
 fun cleanSubject(raw:String):String{
  var x=raw
  val drop=listOf("show me","let me see","can i see","could i see","i want to see","i wanna see","find","search for","search","look for","get me","give me","bring","pictures of","picture of","images of","image of","photos of","photo of","pics of","pic of","pictures","picture","images","image","photos","photo","pics","pic","some","any","a few","examples of","example of","examples","example","please","online","on the internet","of","the","a","an")
  var changed=true
  while(changed){changed=false
   for(d in drop){if(x==d){x="";changed=true}
    else if(x.startsWith(d+" ")){x=x.removePrefix(d).trim();changed=true}
    else if(x.endsWith(" "+d)){x=x.removeSuffix(d).trim();changed=true}}}
  return x.trim()}
 val pronouns=setOf("some","any","it","them","that","this","those","these","examples","example","one","more","")
 // what does X look like / what X looks like
 Regex("what does (.+?) look like").find(t)?.let{
  val subj=cleanSubject(it.groupValues[1])
  if(subj !in pronouns)return PicIntent("clear",subj)}
 Regex("(.+?) looks like what").find(t)?.let{
  val subj=cleanSubject(it.groupValues[1])
  if(subj !in pronouns)return PicIntent("clear",subj)}
 val picNoun=Regex("\\b(pics|pic|pictures|picture|images|image|photos|photo)\\b").containsMatchIn(t)
 val seeVerb=listOf("show me","let me see","can i see","could i see","i want to see","i wanna see","see what","look like").any{t.contains(it)}
 val findVerb=Regex("^(find|search|look for|get me)\\b").containsMatchIn(t)
 val exampleAsk=t.contains("example")
 if(picNoun||seeVerb||exampleAsk||(findVerb&&picNoun)){
  val subj=cleanSubject(t)
  if(subj !in pronouns&&subj.length>=2)return PicIntent("clear",subj)
  if(contextSubject.isNotBlank())return PicIntent("context",contextSubject)
  return PicIntent("unclear","")}
 if(t in listOf("show me some","show some","some","any","more","show more","let me see","can i see")){
  if(contextSubject.isNotBlank())return PicIntent("context",contextSubject)
  return PicIntent("unclear","")}
 return PicIntent("none","")}

data class SearchReport(val summary:String,val steps:List<String>,val evidence:String,val images:List<String>)
suspend fun ownSearch(qIn:String):SearchReport{return withContext(Dispatchers.IO){
 val q=cleanSearchQuery(qIn)
 val words=q.lowercase().split(Regex("[^a-z0-9]+")).filter{it.length>2&&it !in setOf("who","what","the","is","are","how","when","where","why","best","show","give","tell","about","recipe","recipes")}
 val nameLike=words.size in 1..2
 val results=mutableListOf<OwnResult>();val steps=mutableListOf<String>();val images=mutableListOf<String>()
 fun candidate(title:String):String=title.split(Regex("\\s+[-|–—:]\\s+"))[0].trim()
 fun scoreParts(title:String,snip:String,source:String):Pair<Int,String>{
  var sc=0;val why=mutableListOf<String>()
  for(w in words){if(wholeWord(title,w)){sc+=3;why.add("title has $w +3")}
   if(wholeWord(snip,w)){sc+=1;why.add("text has $w +1")}}
  if(words.isNotEmpty()&&words.all{wholeWord(title,it)}){sc+=5;why.add("all words in title +5")}
  if(source=="Wikipedia"){sc+=4;why.add("Wikipedia trust +4")}
  if(nameLike){val cand=candidate(title).lowercase();val target=q.lowercase()
   if(cand.replace(" ","")==target.replace(" ","")){sc+=20;why.add("EXACT name +20")}
   else if(cand.startsWith(target+" ")){sc+=10;why.add("name starts with $target +10")}
   else if(wholeWord(cand,target)){sc+=6;why.add("name contains $target +6")}}
  return sc to why.joinToString(", ")}
 steps.add("PLACE:DuckDuckGo|I entered DuckDuckGo and typed \""+q+"\". I read the result titles and short texts like a human scanning a page, only faster.")
 try{val enc=java.net.URLEncoder.encode(q,"UTF-8")
  val ddg=fetchUrl("https://html.duckduckgo.com/html/?q="+enc)
  val links=Regex("result__a\" href=\"([^\"]+)\"[^>]*>(.*?)</a>").findAll(ddg).toList()
  val snips=Regex("result__snippet[^>]*>(.*?)</a>").findAll(ddg).map{stripHtml(it.groupValues[1])}.toList()
  steps.add("PLACE:DuckDuckGo|DuckDuckGo gave me "+links.size+" results. I kept the first "+minOf(8,links.size)+" to compare.")
  for(i in 0 until minOf(8,links.size)){var url=links[i].groupValues[1].replace("&amp;","&")
   val ud=Regex("uddg=([^&]+)").find(url)?.groupValues?.get(1);if(ud!=null)url=java.net.URLDecoder.decode(ud,"UTF-8")
   val title=stripHtml(links[i].groupValues[2]);val sn=snips.getOrNull(i)?:""
   val (sc,why)=scoreParts(title,sn,"DuckDuckGo")
   results.add(OwnResult(title,url,sn,"DuckDuckGo",sc))}
 }catch(e:Exception){steps.add("PLACE:DuckDuckGo|DuckDuckGo refused me or data failed. I moved on instead of stopping.")}
 steps.add("PLACE:Wikipedia|I entered Wikipedia and searched \""+q+"\" to check the trusted side.")
 try{val enc=java.net.URLEncoder.encode(q,"UTF-8")
  val wiki=fetchUrl("https://en.wikipedia.org/w/api.php?action=query&list=search&format=json&srlimit=3&srsearch="+enc)
  val arr=org.json.JSONObject(wiki).optJSONObject("query")?.optJSONArray("search")
  steps.add("PLACE:Wikipedia|Wikipedia gave me "+(arr?.length()?:0)+" results to compare against DuckDuckGo.")
  if(arr!=null)for(i in 0 until arr.length()){val o=arr.optJSONObject(i)?:continue
   val title=o.optString("title");val sn=stripHtml(o.optString("snippet"))
   val (sc,why)=scoreParts(title,sn,"Wikipedia")
   results.add(OwnResult(title,"https://en.wikipedia.org/wiki/"+title.replace(" ","_"),sn,"Wikipedia",sc))}
  val img=fetchUrl("https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch="+enc+"&gsrlimit=3&prop=pageimages&piprop=thumbnail&pithumbsize=1000&format=json")
  val pages=org.json.JSONObject(img).optJSONObject("query")?.optJSONObject("pages")
  if(pages!=null){val keys=pages.keys();while(keys.hasNext()){val p=pages.optJSONObject(keys.next())
   val th=p?.optJSONObject("thumbnail")?.optString("source")?:"";if(th.isNotBlank())images.add(th)}}
 }catch(e:Exception){steps.add("PLACE:Wikipedia|Wikipedia refused me or data failed. I compared what I already had.")}
 // frequency: name that appears most across searches
 val freq=mutableMapOf<String,Int>()
 for(r in results){val c=candidate(r.title);if(c.length in 2..40)freq[c]=(freq[c]?:0)+1}
 val ranked0=results.distinctBy{it.url}.map{r->
  val f=freq[candidate(r.title)]?:1
  val bonus=if(f>1)(f-1)*4 else 0
  r.copy(score=r.score+bonus)}.sortedByDescending{it.score}
 val ranked=ranked0.take(6)
 steps.add("Comparing everything|I gave every result points: title words, text words, Wikipedia trust"+(if(nameLike)", exact name first, then names containing it" else "")+", and names appearing again and again across searches.")
 ranked.forEachIndexed{i,r->
  val (base,why)=scoreParts(r.title,r.snip,r.source)
  val f=freq[candidate(r.title)]?:1
  steps.add("Points "+(i+1)+" of "+ranked.size+"|"+r.score+" points — "+r.title.take(70)+" ("+r.source+")"+(if(why.isNotBlank())". Why: "+why else "")+(if(f>1)". Appeared "+f+" times, frequency bonus +"+((f-1)*4) else ""))}
 val exact=if(nameLike)ranked.firstOrNull{candidate(it.title).replace(" ","").equals(q.replace(" ",""),true)} else null
 val mostFreq=freq.entries.filter{it.key.lowercase()!=q.lowercase()}.maxByOrNull{it.value}
 if(nameLike){
  if(exact!=null)steps.add("Name check|I looked for someone called just \""+q+"\" first, and I found the exact one. That wins over every longer name.")
  else steps.add("Name check|No one called just \""+q+"\" appeared. So I looked at names containing it"+(if(mostFreq!=null&&mostFreq.value>1)", and \""+mostFreq.key+"\" appeared most ("+mostFreq.value+" times), so that is my main suspect." else ", and went with the highest points."))}
 val resolved=exact?.let{candidate(it.title)}?:mostFreq?.takeIf{it.value>1}?.key?:ranked.firstOrNull()?.let{candidate(it.title)}?:q
 val allSnip=ranked.joinToString(" "){it.snip}.lowercase()
 val contextWord=listOf("singer","utaite","artist","actor","actress","rapper","footballer","writer","author","anime","recipe","food").firstOrNull{allSnip.contains(it)}?.let{if(it=="utaite")"singer" else it}?:""
 val picQuery=(resolved+" "+contextWord).trim()
 val doorImgs=fetchPictures(picQuery,"",true)
 steps.add("PLACE:DuckDuckGo Images|I entered the images side and searched \""+picQuery+"\" — the resolved subject, not your raw words, so lookalike meanings cannot sneak in. Kept "+doorImgs.size+" picture(s) for the end of my summary.")
 // arranged summary in own words
 val out=StringBuilder()
 if(ranked.isEmpty()){
  out.append("I searched, Administrator, but nothing came back.\n\n")
  out.append("Data may be off, or every door refused me. Check my thinking to see exactly where I went.")
 }else{
  val top=ranked[0]
  out.append(resolved.uppercase()).append("\n\n")
  if(nameLike&&exact!=null)out.append("That is **").append(resolved).append("**, Administrator — the exact name you meant")
   .append(if(q.contains(" ")&&!resolved.contains(" "))", just written joined together" else "").append(".\n\n")
  else if(nameLike&&mostFreq!=null&&mostFreq.value>1)out.append("Nobody called just **").append(q).append("** appeared, Administrator. The name that kept appearing across my searches is **").append(resolved).append("** (").append(mostFreq.value).append(" times), so that is who I am going with.\n\n")
  else out.append("After comparing all my searches, Administrator, this is the strongest result: **").append(resolved).append("**.\n\n")
  // sentence-level summary brain
  val junk=listOf("playlist","views","streaming","subscribe","http","www.","click","sign up","log in","cookie","advertisement")
  val factWords=listOf("is a","is an","known for","well-known","since","signed","first","born","singer","artist","actor","actress","rapper","released","debut","member","from","pronounced","active")
  fun clusterOf(r:OwnResult):String{val h=(r.title+" "+r.snip).lowercase()
   return when{
    listOf("singer","song","album","music","utaite","vocal","charting","single").any{h.contains(it)}->"music"
    listOf("football","club","league","stadium","association football").any{h.contains(it)}->"football"
    listOf("actor","actress","film","movie").any{h.contains(it)}->"film"
    listOf("recipe","ingredients","cook","minutes").any{h.contains(it)}->"food"
    else->"other"}}
  val clusterScores=ranked.groupBy{clusterOf(it)}.mapValues{e->e.value.sumOf{it.score}}
  val winCluster=clusterScores.filter{it.key!="other"}.maxByOrNull{it.value}?.key
  val displayRanked=if(winCluster!=null&&clusterScores.size>1)ranked.filter{clusterOf(it)==winCluster||clusterOf(it)=="other"} else ranked
  if(winCluster!=null&&clusterScores.size>1)steps.add("Same name, different people|Results split into groups: "+clusterScores.entries.joinToString(", "){it.key+" "+it.value+" points"}+". I kept only the winning group ("+winCluster+") so two different "+resolved+"s never mix in one summary.")
  val sentences=mutableListOf<Pair<Int,String>>()
  for(r in displayRanked){
   val clean=r.snip.replace(Regex("https?://\\S+"),"").replace(Regex("\\s+")," ").trim()
   for(rawSent in clean.split(Regex("(?<=[.!?])\\s+"))){
    val sent=rawSent.trim().trim('•','-',' ')
    if(sent.length !in 35..280)continue
    if(sent.first().isLowerCase())continue
    if(sent.contains("[")||sent.any{it in "əɪŋˈːɑɔɛʃʒ"})continue
    if(sent.endsWith("..."))continue
    val low=sent.lowercase()
    if(junk.any{low.contains(it)})continue
    val letters=sent.filter{it.isLetter()}
    if(letters.isEmpty())continue
    val asciiRatio=letters.count{it.code<128}.toFloat()/letters.length
    if(asciiRatio<0.85f)continue
    var sc=r.score
    for(w in factWords)if(low.contains(w))sc+=4
    if(low.replace(" ","").contains(resolved.lowercase().replace(" ","")))sc+=6
    if(Regex("\\b(19|20)\\d{2}\\b").containsMatchIn(sent))sc+=3
    if(sent.contains("..."))sc-=4
    sentences.add(sc to sent)}}
  val picked=mutableListOf<String>()
  for((sc,sent) in sentences.sortedByDescending{it.first}){
   val wordsSet=sent.lowercase().split(Regex("[^a-z0-9]+")).filter{it.length>3}.toSet()
   val overlap=picked.any{p->val pw=p.lowercase().split(Regex("[^a-z0-9]+")).filter{it.length>3}.toSet()
    pw.isNotEmpty()&&wordsSet.intersect(pw).size.toFloat()/minOf(wordsSet.size,pw.size)>0.55f}
   if(!overlap)picked.add(sent)
   if(picked.size>=9)break}
  steps.add("Summarising|I broke every result into sentences, threw out playlist junk, links and non-English lines, scored the fact sentences, removed repeats, and kept "+picked.size+" for my own summary.")
  fun polish(tIn:String):String{
   var t=tIn.replace(Regex("\\([^)]*\\)")," ")
    .replace(Regex("\\s+")," ").replace(" ,",",").replace(" .",".")
    .replace("Youtube","YouTube").replace("well-known","well known")
    .trim().trim(',',';')
   t=t.replaceFirstChar{it.uppercase()}
   if(t.isNotEmpty()&&t.last() !in ".!?")t+="."
   return t}
  val polished=picked.map{polish(it)}.filter{it.length>=30}.distinct()
  val definition=polished.firstOrNull{val l=it.lowercase();l.contains(" is a ")||l.contains(" is an ")}?:polished.firstOrNull()
  val rest=polished.filter{it!=definition}.sortedBy{p->
   Regex("\\b(19|20)\\d{2}\\b").find(p)?.value?.toIntOrNull()?:9999}
  if(definition!=null){
   out.append("WHO OR WHAT THIS IS\n").append(definition).append("\n")
   val known=rest.filter{val l=it.lowercase();listOf("known for","famous","best known","recognised","recognized").any{x->l.contains(x)}}
   val story=rest.filter{it !in known}
   if(known.isNotEmpty()){out.append("\nWHAT THEY ARE KNOWN FOR\n")
    for(p in known)out.append(p).append(" ")
    out.append("\n")}
   if(story.isNotEmpty()){out.append("\nTHE STORY SO FAR\n")
    for(p in story)out.append(p).append(" ")
    out.append("\n")}}
  else out.append("The results confirmed the name, Administrator, but gave me no clean English facts to summarise. Check my thinking for the scoreboard.\n")
  out.append("\nWHERE IT CAME FROM\n")
  for(r in displayRanked.take(3))out.append("• ").append(r.source).append(": ").append(r.title.take(80)).append("\n")
 }
 val evidence=ranked.joinToString("\n\n"){r->"["+r.score+" points | "+r.source+"] "+r.title+"\n"+r.snip.take(400)+"\n"+r.url}
 SearchReport(out.toString().trim(),steps,evidence,(doorImgs+images).distinct().take(3))}}
suspend fun tavilyImages(q:String,key:String):List<String>{return withContext(Dispatchers.IO){
 if(key.isBlank())return@withContext emptyList()
 try{val body=org.json.JSONObject().put("query",q.take(300)).put("max_results",3).put("include_images",true)
  val con=URL("https://api.tavily.com/search").openConnection() as HttpURLConnection
  con.requestMethod="POST";con.doOutput=true;con.connectTimeout=15000;con.readTimeout=30000
  con.setRequestProperty("Content-Type","application/json");con.setRequestProperty("Authorization","Bearer "+key.filter{!it.isWhitespace()})
  con.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}
  if(con.responseCode !in 200..299)return@withContext emptyList()
  val arr=org.json.JSONObject(con.inputStream.bufferedReader().readText()).optJSONArray("images")?:return@withContext emptyList()
  val out=mutableListOf<String>();for(i in 0 until minOf(3,arr.length())){val u=arr.optString(i);if(u.startsWith("http"))out.add(u)}
  out}catch(e:Exception){emptyList()}}}
fun sdTreeUri(ctx:Context):Uri?{val v=ctx.getSharedPreferences("zenni_sd",Context.MODE_PRIVATE).getString("tree","")?:""
 return if(v.isBlank())null else try{Uri.parse(v)}catch(e:Exception){null}}
fun sdMakeFolders(ctx:Context,tree:Uri):Boolean{return try{
 val rootId=android.provider.DocumentsContract.getTreeDocumentId(tree)
 for(name in listOf("library","knowledge","tests","code","cache")){
  try{android.provider.DocumentsContract.createDocument(ctx.contentResolver,
   android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,rootId),
   android.provider.DocumentsContract.Document.MIME_TYPE_DIR,name)}catch(e:Exception){}}
 true}catch(e:Exception){false}}
fun sdWriteTest(ctx:Context,name:String,text:String):Boolean{return try{
 val tree=sdTreeUri(ctx)?:return false
 val rootId=android.provider.DocumentsContract.getTreeDocumentId(tree)
 val kidsUri=android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree,rootId)
 var testsId:String?=null
 ctx.contentResolver.query(kidsUri,arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME),null,null,null)?.use{c->
  while(c.moveToNext()){if(c.getString(1)=="tests")testsId=c.getString(0)}}
 val parentId=testsId?:rootId
 val doc=android.provider.DocumentsContract.createDocument(ctx.contentResolver,
  android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,parentId),"text/plain",name)?:return false
 ctx.contentResolver.openOutputStream(doc)?.use{it.write(text.toByteArray(Charsets.UTF_8))};true
}catch(e:Exception){false}}

suspend fun tavilySearch(q:String,key:String):String{return withContext(Dispatchers.IO){
 if(key.isBlank())return@withContext ""
 try{
  val body=org.json.JSONObject().put("query",q.take(400)).put("search_depth","advanced").put("max_results",6).put("include_answer",false).put("include_raw_content",false)
  val con=URL("https://api.tavily.com/search").openConnection() as HttpURLConnection
  con.requestMethod="POST";con.doOutput=true;con.connectTimeout=20000;con.readTimeout=45000
  con.setRequestProperty("Content-Type","application/json");con.setRequestProperty("Authorization","Bearer "+key.filter{!it.isWhitespace()})
  con.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}
  val code=con.responseCode;val text=(if(code in 200..299)con.inputStream else con.errorStream)?.bufferedReader()?.readText()?:return@withContext ""
  if(code !in 200..299)return@withContext ""
  val arr=org.json.JSONObject(text).optJSONArray("results")?:return@withContext ""
  val out=StringBuilder()
  for(i in 0 until arr.length()){val o=arr.optJSONObject(i)?:continue
   out.append("Source: ").append(o.optString("title")).append(" | ").append(o.optString("url"))
   val d=o.optString("published_date");if(d.isNotBlank()&&d!="null")out.append(" | ").append(d)
   out.append("\n").append(o.optString("content").replace(Regex("\\s+")," ").take(900)).append("\n\n")}
  out.toString().take(7000)
 }catch(e:Exception){""}}}
suspend fun webSearch(q:String,tavilyKey:String=""):String{
 if(tavilyKey.isBlank())return ""
 val tv=tavilySearch(q,tavilyKey)
 return if(tv.isBlank())"" else "TAVILY SUPPLEMENT (raw material, rewrite, never copy):\n"+tv}
fun recallKnowledge(ctx:Context,q:String):String?{
 val stop=setOf("who","what","is","the","in","your","memory","remember","tell","me","about","do","you","know","saved","save","administrator","zenni","real","name","prefer","called","normal","day","which","year","when","she","her","him","his","born","birth","birthday","age","debut","song","first","answer","number","question","questions","define","term","explain","list","discuss","describe","part","give","show","again","that","this","from","with","for","and","are","was","were")
 val words=q.lowercase().split(Regex("[^a-z0-9]+")).filter{it.length>2&&it !in stop}
 val partRef=Regex("(\\d+)\\s*\\(?([a-z])\\)?\\b").find(q.lowercase())?.let{it.groupValues[1]+it.groupValues[2]}
 // Search separated parts first
 try{val arr=org.json.JSONArray(ctx.getSharedPreferences("zenni_parts",Context.MODE_PRIVATE).getString("parts","[]"))
  val numRef=Regex("number\\s*(\\d+)").find(q.lowercase())?.groupValues?.get(1)
  if(numRef!=null){val secs=mutableMapOf<String,org.json.JSONObject>()
   for(i in 0 until arr.length()){val o=arr.optJSONObject(i)?:continue;val part=o.optString("part")
    if(part.startsWith(numRef)&&part.length<=2){val old=secs[part];if(old==null||o.optString("body").length>old.optString("body").length)secs[part]=o}}
   if(secs.isNotEmpty())return secs.entries.sortedBy{it.key}.joinToString("\n\n"){it.value.optString("title")+"\n"+it.value.optString("body")}}
  var best:org.json.JSONObject?=null;var bestScore=0
  for(i in 0 until arr.length()){val o=arr.optJSONObject(i)?:continue
   val title=o.optString("title").lowercase();val topic=o.optString("topic").lowercase();val body=o.optString("body").lowercase()
   fun hit(text:String,w:String):Boolean{return text.contains(w)||(w.length>=5&&text.split(Regex("[^a-z0-9]+")).any{it.startsWith(w.take(5))})}
   var score=words.count{w->hit(title,w)}*3+words.count{w->hit(topic,w)}*2+words.count{w->hit(body,w)}
   if(words.size<=3&&title.contains("define"))score+=4
   if(partRef!=null&&o.optString("part")==partRef)score+=6
   if(score>bestScore){bestScore=score;best=o}}
  if(best!=null&&bestScore>=4){
   val t=best.optString("title");val b=best.optString("body")
   return if(b.startsWith(t.take(30)))b else t+"\n"+b}
 }catch(e:Exception){}
 if(words.isEmpty())return null
 val items=loadKnowledge(ctx).split("\n").filter{it.isNotBlank()};if(items.isEmpty())return null
 var best:String?=null;var bestScore=0
 val expiring=listOf("latest","news","price","version","today","current","score").any{q.lowercase().contains(it)}
  for(it in items){val low=it.lowercase();val qpart=low.substringBefore(" a: ")
   if(expiring){val ts=Regex("\\[ts:(\\d+)\\]").find(it)?.groupValues?.get(1)?.toLongOrNull()?:0L
    if(ts>0L&&System.currentTimeMillis()-ts>86400000L)continue}
  if(words.none{w->qpart.contains(w)||low.contains(w)})continue
  val score=words.count{w->low.contains(w)}+words.count{w->qpart.contains(w)}*2
  if(score>bestScore){bestScore=score;best=it}}
 val asksMemory=q.lowercase().let{it.contains("memory")||it.contains("remember")||it.contains("saved")}
 if(best!=null&&(bestScore>=2||(asksMemory&&bestScore>=1))){
  val a=best.substringAfter(" A: ","");if(a.isNotBlank())return a.take(2000)}
 return null}


object ZenniVoice{
 var tts:TextToSpeech?=null; var ready=false
 fun init(ctx:Context){if(tts!=null)return
  tts=TextToSpeech(ctx.applicationContext){status->
   if(status==TextToSpeech.SUCCESS){ready=true
    tts?.language=Locale.US;tts?.setPitch(1.0f);tts?.setSpeechRate(1.0f)
    val voices=tts?.voices?.filter{it.locale.language=="en"&&!it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)}?:emptyList()
    val v=voices.filter{it.locale.country=="US"&&!it.isNetworkConnectionRequired}
      .sortedWith(compareByDescending<android.speech.tts.Voice>{it.quality}.thenBy{it.latency})
      .firstOrNull{val n=it.name.lowercase();n.contains("female")||n.contains("-f-")||n.endsWith("f")||n.contains("sfg")||n.contains("tpf")||n.contains("iol")}
      ?:voices.filter{it.locale.country=="US"&&!it.isNetworkConnectionRequired}
        .sortedWith(compareByDescending<android.speech.tts.Voice>{it.quality}.thenBy{it.latency}).firstOrNull()
    if(v!=null)tts?.voice=v}}}
 fun speak(text:String){if(!ready)return
  val clean=text.replace(Regex("[^\\p{L}\\p{N} .,!?;:'\\-]")," ").replace(Regex("\\s+")," ").trim()
  if(clean.isNotBlank())tts?.speak(clean.take(900),TextToSpeech.QUEUE_FLUSH,null,"zenni")}
 fun stop(){tts?.stop()}
}


class IntentRead(val parts:String,val chosen:String,val target:String,val runner:String,val why:String)

fun isKnownWord(w:String):Boolean{
 val known=setOf("hi","hello","hey","bye","goodbye","yo","yes","no","ok","okay","again","thanks","thank","please","sorry","zenni","administrator","night","morning","afternoon","evening","wow","lol","haha","hahaha","lmao","omg","hmm","uh","um","ah","oh","eh","yay","oops","wait","stop","come","go","dance","sing","open","close","camera","phone","call","text","play","pause","next","back","home","love","hate","good","bad","fine","tired","hungry","happy","sad","angry","bored","sick","hot","cold","ready","done","sure","maybe","really","seriously","exactly","true","false","right","wrong","same","different","now","later","today","tomorrow","yesterday","here","there","where","when","why","how","what","who","which","this","that","it","you","me","we","they","food","water","money","work","school","house","car","music","movie","game","book","story","code","app","name","time","day","man","woman","boy","girl","friend","mother","father","brother","sister","gym","cat","dog","sun","moon","rain","fire","king","queen","god","help","look","see","hear","talk","speak","listen","read","write","eat","sleep","wake","run","walk","sit","stand","smile","laugh","cry","think","know","want","need","like","feel","remember","forget","search","find","make","create","fix","send","show","tell","ask","answer","question","meaning","define","word","english","nigeria","abuja","lagos")
 return w in known||w.length<4
}
fun breakdownIntent(raw:String):IntentRead{
 val t=raw.lowercase().trim().trim('.','!','?')
 val words=t.split(Regex("[^a-z0-9']+")).filter{it.isNotBlank()}
 val segments=raw.split(Regex("[,;]|\\band then\\b|\\bthen\\b",RegexOption.IGNORE_CASE)).map{it.trim()}.filter{it.isNotBlank()}
 val signals=mutableListOf<String>()
 val scores=mutableMapOf<String,Int>()
 fun add(k:String,v:Int,why:String){scores[k]=(scores[k]?:0)+v;signals.add(why)}
 var target=""
 val meanMatch=Regex("(?:what does|what do) ([a-z][a-z'-]*) mean|meaning of ([a-z][a-z'-]*)|define (?:the term |the |term )?([a-z][a-z'-]*)|definition of ([a-z][a-z'-]*)").find(t)
 if(meanMatch!=null){target=meanMatch.groupValues.drop(1).firstOrNull{it.isNotBlank()}?:"";add("dictionary",90,"asks for a meaning")}
 if(words.size==1&&words[0].all{it.isLetter()}&&!isKnownWord(words[0])){target=words[0];add("dictionary",70,"single uncommon word with no other signal, most likely wants its meaning")}
 if(words.size==1&&isKnownWord(words[0]))add("conversation",75,"single known word, treated as talk or a command, not a dictionary lookup")
 if(t.contains("remind me"))add("reminder",90,"contains remind me")
 if(words.firstOrNull() in listOf("hi","hello","hey","bye","goodbye","morning","night")||t.startsWith("good "))add("greeting or farewell",80,"starts like entering or leaving talk")
 if(t in listOf("again","say that again","repeat that"))add("repeat",90,"asks to repeat")
 if(t.contains("who are you")||t.contains("who am i")||t.contains("your name"))add("identity",85,"asks who someone is")
 if(listOf("write","create","make","code","story","poem","translate","summarize","summarise").any{t.contains(it)})add("create",60,"asks to make something")
 if(words.firstOrNull() in listOf("who","what","when","where","why","how","which"))add("question",55,"starts with a question word")
 if(t.contains("search")||t.contains("look up")||t.contains("latest"))add("search",65,"asks to look something up")
 if(scores.isEmpty())add("conversation",40,"no strong signal, treated as normal talk")
 val ranked=scores.entries.sortedByDescending{it.value}
 val chosen=ranked[0].key; val runner=ranked.getOrNull(1)?.key?:"nothing else close"
 val parts="Parts: "+segments.joinToString(" | "){it.take(50)}+". Signals: "+signals.joinToString("; ")+"."
 return IntentRead(parts,chosen,target,runner,"chose "+chosen+" ("+ranked[0].value+") over "+runner+(ranked.getOrNull(1)?.let{" ("+it.value+")"}?:""))
}
suspend fun dictionaryLookup(ctx:Context,word:String):String{return withContext(Dispatchers.IO){
 val w=word.lowercase().trim()
 val prefs=ctx.getSharedPreferences("zenni_dictionary",Context.MODE_PRIVATE)
 prefs.getString(w,null)?.let{return@withContext it+"\n\nFrom my saved dictionary. No data used."}
 val json=fetchUrl("https://api.dictionaryapi.dev/api/v2/entries/en/"+java.net.URLEncoder.encode(w,"UTF-8"))
 if(json.isBlank())return@withContext "I do not have \""+w+"\" saved yet, and my dictionary source did not answer. Data may be off. Ask me again when data is on and I will save it for offline."
 try{
  val arr=org.json.JSONArray(json); val first=arr.optJSONObject(0)?:return@withContext "I could not find \""+w+"\" in my dictionary, Administrator. Check the spelling and ask again."
  val phon=first.optString("phonetic")
  val out=StringBuilder(); out.append(w.replaceFirstChar{it.uppercase()})
  if(phon.isNotBlank())out.append("  ").append(phon)
  val meanings=first.optJSONArray("meanings")
  if(meanings!=null)for(i in 0 until minOf(3,meanings.length())){
   val m=meanings.optJSONObject(i)?:continue
   val defs=m.optJSONArray("definitions"); val d=defs?.optJSONObject(0)?:continue
   out.append("\n\n").append(m.optString("partOfSpeech")).append(": ").append(d.optString("definition"))
   val ex=d.optString("example"); if(ex.isNotBlank())out.append("\nExample: ").append(ex)
  }
  val result=out.toString().trim()
  if(result.length>w.length)prefs.edit().putString(w,result).apply()
  result
 }catch(e:Exception){"I could not find \""+w+"\" in my dictionary, Administrator. Check the spelling and ask again."}
}}


suspend fun ocrImageMap(ctx:Context,uri:Uri):String{
 return try{
  val bmp=withContext(Dispatchers.IO){ctx.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it)}}
  if(bmp==null)return ""
  val recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
  val result=suspendCancellableCoroutine<com.google.mlkit.vision.text.Text?> {cont->
   recognizer.process(InputImage.fromBitmap(bmp,0))
    .addOnSuccessListener{if(cont.isActive)cont.resume(it)}
    .addOnFailureListener{if(cont.isActive)cont.resume(null)}}
  if(result==null||result.text.isBlank())return "NO_TEXT_FOUND"
  val out=StringBuilder();out.append("Image size ").append(bmp.width).append("x").append(bmp.height).append("\n")
  for(block in result.textBlocks){for(line in block.lines){
   val r=line.boundingBox
   val horiz=if(r==null)"centre" else if((r.left+r.right)/2<bmp.width/3)"left" else if((r.left+r.right)/2>2*bmp.width/3)"right" else "centre"
   val vert=if(r==null)"middle" else if((r.top+r.bottom)/2<bmp.height/3)"top" else if((r.top+r.bottom)/2>2*bmp.height/3)"bottom" else "middle"
   out.append("text at ").append(vert).append(" ").append(horiz).append(": \"").append(line.text).append("\"\n")
   if(out.length>3500)break
  }}
  out.toString()
 }catch(e:Exception){""}
}



fun extractPdfTextLayer(bytes:ByteArray):String{
 val raw=String(bytes,Charsets.ISO_8859_1);val out=StringBuilder();var idx=0
 fun clean(t:String):String{var r=t.replace("\\(","(").replace("\\)",")").replace("\\\\","\\")
  r=Regex("\\\\n|\\\\r").replace(r," ");r=Regex("\\\\([0-7]{3})").replace(r){it.groupValues[1].toInt(8).toChar().toString()};return r}
 while(true){val st=raw.indexOf("stream",idx);if(st<0)break
  var ds=st+6;if(ds<raw.length&&raw[ds]=='\r')ds++;if(ds<raw.length&&raw[ds]=='\n')ds++
  val en=raw.indexOf("endstream",ds);if(en<0)break
  if(raw.substring(maxOf(0,st-250),st).contains("EmbeddedFile")){idx=en+9;continue}
  val chunk=bytes.copyOfRange(ds,en)
  fun inflate(b:ByteArray):ByteArray?=try{java.util.zip.InflaterInputStream(java.io.ByteArrayInputStream(b)).readBytes()}catch(e:Exception){null}
  fun ascii85(b:ByteArray):ByteArray{val t=String(b,Charsets.ISO_8859_1).replace("<~","").replace("~>","").filter{!it.isWhitespace()}
   val o=java.io.ByteArrayOutputStream();var i=0
   while(i<t.length){if(t[i]=='z'){o.write(byteArrayOf(0,0,0,0));i++;continue}
    val grp=t.substring(i,minOf(i+5,t.length));var v=0L;for(c in grp)v=v*85+(c.code-33)
    for(k in 0 until 5-grp.length)v=v*85+84
    val n=if(grp.length<5)grp.length-1 else 4
    for(k in 0 until n)o.write(((v shr (24-8*k)) and 255).toInt());i+=5}
   return o.toByteArray()}
  val data=inflate(chunk)?:inflate(ascii85(chunk))?:chunk
  val txt=String(data,Charsets.ISO_8859_1)
  if(txt.contains("Tj")||txt.contains("TJ")){
   for(m in Regex("\\((?:\\\\.|[^\\\\()])*\\)\\s*Tj").findAll(txt))out.append(clean(m.value.substring(1,m.value.lastIndexOf(')')))).append("\n")
   for(m in Regex("\\[((?:\\\\.|[^\\]])*)\\]\\s*TJ").findAll(txt)){
    val parts=Regex("\\((?:\\\\.|[^\\\\()])*\\)").findAll(m.groupValues[1]).map{clean(it.value.drop(1).dropLast(1))}.joinToString("")
    if(parts.isNotBlank())out.append(parts).append("\n")}
   for(m in Regex("<([0-9A-Fa-f\\s]{4,})>\\s*Tj").findAll(txt)){
    val hex=m.groupValues[1].replace(Regex("\\s"),"");val sb=StringBuilder()
    var i=0;while(i+3<hex.length){val code=hex.substring(i,i+4).toIntOrNull(16)?:0;if(code in 32..126)sb.append(code.toChar());i+=4}
    if(sb.isNotBlank())out.append(sb).append("\n")}}
  idx=en+9}
 return out.toString().trim()}

suspend fun readPdfText(ctx:Context,uri:Uri):String{
 return try{
  val layer=withContext(Dispatchers.IO){try{ctx.contentResolver.openInputStream(uri)?.use{extractPdfTextLayer(it.readBytes())}}catch(e:Exception){null}}?:""
  if(layer.count{it.isLetter()}>80)return "--- PAGE 1 ---\n"+layer
  withContext(Dispatchers.IO){
  val fd=ctx.contentResolver.openFileDescriptor(uri,"r")?:return@withContext ""
  val renderer=android.graphics.pdf.PdfRenderer(fd)
  val recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
  val out=StringBuilder();val total=minOf(renderer.pageCount,30)
  for(p in 0 until total){val page=renderer.openPage(p)
   val scale=1200f/page.width;val bmp=android.graphics.Bitmap.createBitmap(1200,(page.height*scale).toInt().coerceAtLeast(1),android.graphics.Bitmap.Config.ARGB_8888)
   bmp.eraseColor(android.graphics.Color.WHITE);page.render(bmp,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);page.close()
   val result=suspendCancellableCoroutine<com.google.mlkit.vision.text.Text?> {cont->
    recognizer.process(InputImage.fromBitmap(bmp,0)).addOnSuccessListener{if(cont.isActive)cont.resume(it)}.addOnFailureListener{if(cont.isActive)cont.resume(null)}}
   out.append("\n--- PAGE ").append(p+1).append(" ---\n").append(result?.text?:"").append("\n");bmp.recycle()}
  if(renderer.pageCount>30)out.append("\n[Only first 30 pages read]\n")
  renderer.close();fd.close();val done=out.toString();if(done.count{it.isLetter()}<20)"" else done.trim()}}catch(e:Exception){""}}
fun pdfHeadlines(pdf:String):List<String>{
 return pdf.lines().map{it.trim()}.filter{!it.startsWith("--- PAGE")}.filter{l->val letters=l.filter{it.isLetter()}
  (letters.length>3&&letters.all{it.isUpperCase()}&&l.length<120)||Regex("^\\d+(\\.\\d+)?\\s*\\(?[a-z]?\\)?\\s+.{4,80}$").matches(l)}}
fun pickPdfSection(pdf:String,ask:String):Pair<String,String>{
 val lines=pdf.lines();val starts=mutableListOf<Int>()
 for(i in lines.indices){val l=lines[i].trim();val letters=l.filter{it.isLetter()}
  if(!l.startsWith("--- PAGE")&&((letters.length>3&&letters.all{it.isUpperCase()}&&l.length<120)||Regex("^\\d+(\\.\\d+)?\\s*\\(?[a-z]?\\)?\\s+.{4,80}$").matches(l)))starts.add(i)}
 if(starts.isEmpty())return "Whole PDF" to pdf.take(6000)
 val low=ask.lowercase();val secNum=Regex("(?:section|part|number|no\\.?|question)\\s*(\\d+(?:\\.\\d+)?\\s*\\(?[a-z]?\\)?)").find(low)?.groupValues?.get(1)?.replace(" ","")
 val stop=setOf("bring","out","give","show","from","pdf","section","part","under","what","does","explain","summarize","summarise","about","that","this","with","where","which","tell","read","answer","question","questions")
 val words=low.split(Regex("[^a-z0-9]+")).filter{it.length>3&&it !in stop}
 var best=starts[0];var bestScore=-1
 for(si in starts.indices){val st=starts[si];val en=if(si+1<starts.size)starts[si+1] else lines.size
  val head=lines[st].trim();val body=lines.subList(st,minOf(en,st+80)).joinToString(" ").lowercase()
  var score=0
  if(secNum!=null&&head.lowercase().replace(" ","").startsWith(secNum))score+=100
  for(w in words){if(head.lowercase().contains(w))score+=10;if(body.contains(w))score+=1}
  if(score>bestScore){bestScore=score;best=st}}
 val idx=starts.indexOf(best);val end=if(idx+1<starts.size)starts[idx+1] else lines.size
 return lines[best].trim() to lines.subList(best,end).filter{!it.trim().startsWith("--- PAGE")}.joinToString("\n").trim().take(7000)}

fun emojiReply(msg:String,count:Int):String?{
 val groups=listOf(
  listOf("😂","🤣") to listOf("😂 Okay that one got you. What is so funny, Administrator?","Still laughing? Now I need the story.","Third time. Whatever it is, it is winning. Share it.","You are gone. I will wait here laughing with you 😂","At this point we are just laughing at each other. I accept."),
  listOf("😭","😢","🥲") to listOf("Hey. Why are you crying, Administrator? Talk to me.","Still crying... I am here. What happened?","Third one. This is not a joke anymore, is it? Tell me slowly.","I am not leaving. Cry first, words when you are ready 🫂","Okay, we sit with it together. I am right here."),
  listOf("😔","🥺","😞","☹️") to listOf("That face. What is weighing on you?","Still low? Tell me the part you keep skipping.","Third time, Administrator. Something is really bothering you.","No fixing yet. Just tell me what today did to you.","I am staying. We do not have to solve it this minute."),
  listOf("😡","🤬","😤") to listOf("Who annoyed you? Name them.","Still hot. Vent it here, I can take it.","Third one. Okay, full story, no skipping.","Breathe with me first. Then we plan.","Anger noted and respected. What do you want done about it?"),
  listOf("😍","🥰","❤️","💖","😘") to listOf("Ooh. Who or what got that reaction?","Still in love with it, I see.","Third heart. This is serious now.","Okay lover, tell me everything.","Noted: Administrator is finished. Completely gone 🥰"),
  listOf("😴","🥱","💤") to listOf("Sleepy? How long have you been awake?","Still tired. Rest is calling you by name.","Third yawn. Administrator, go and lie down.","I will keep watch. You rest.","Sleep wins. I will be here when you wake."),
  listOf("🤔","🧐") to listOf("Thinking face. What are we solving?","Still thinking. Say the half-formed part.","Third think. Okay, think out loud with me.","We are stuck in the same spot. New angle?","Brain loading... give me the pieces."),
  listOf("😱","😳","🤯") to listOf("What shocked you like that?","Still shocked. What did you see?","Third one. Okay now I am shocked too.","Tell me before my imagination runs wild.","Administrator.exe has stopped. Restart with details."),
  listOf("🔥") to listOf("Fire. What is hot right now?","Still burning. Show me.","Third flame. It is officially a blaze.","Okay, heat level rising. Continue.","We are cooking now 🔥"),
  listOf("👋","🤗") to listOf("👋 Hey Administrator. I see you.","Waving again? I am still here.","Third wave. Are we doing this all day? I am in.","Okay, wave contest. You are winning.","Hello hello hello. Now talk to me."),
  listOf("💃","🕺","🎶","🎵") to listOf("💃🕺 Music mode. What are we dancing to?","Still dancing. Keep the beat.","Third dance. This is a full performance now.","Encore! Administrator is not stopping.","Okay DJ, next track."),
  listOf("💀") to listOf("💀 Dead. What killed you?","Still dead. Send help or the joke.","Third skull. You are fully gone.","Rest in peace, Administrator. I will tell your story.","Ghost mode activated 👻"),
  listOf("👀") to listOf("👀 I see you looking. What did you find?","Still watching. Spill it.","Third eyes. Something is definitely happening.","We are both watching now. What next?","Suspense is killing me. Talk."),
  listOf("🙏") to listOf("🙏 Please, or thank you? Which one?","Still praying. What are we hoping for?","Third one. I am hoping with you.","Whatever it is, I want it for you too.","Amen to that, Administrator."),
  listOf("👍") to listOf("👍 Approved. Moving on.","Another thumbs up. Confirmed twice.","Third. Officially sealed.","Okay, we agree completely now.","Stamped and delivered 👍"),
  listOf("👎") to listOf("👎 Rejected. What went wrong?","Still no. Tell me what you wanted instead.","Third down. Strong feelings. Explain.","Okay, that one is buried. Next idea?","Noted. Never again."),
  listOf("🥳","🎉") to listOf("🥳 Party? What are we celebrating?","Still celebrating. I want details.","Third party. This is a festival now.","Confetti everywhere. Continue!","Administrator, this joy suits you."),
  listOf("😎") to listOf("😎 Cool mode. What did you just pull off?","Still cool. I see you.","Third shades. Too cool to explain?","Okay, main character energy.","Ice cold, Administrator."),
  listOf("💔") to listOf("💔 Who broke it? Talk to me.","Still hurting. I am here.","Third broken heart. This one is deep.","No jokes from me. Just tell me.","We will mend it slowly, together."),
  listOf("🐱","🐈") to listOf("🐱 Cat. You called my people?","Another cat. The council grows.","Third cat. We are surrounded.","Okay, cat army assembled.","Meow received and understood.")
 )
 for((keys,replies) in groups)if(keys.any{msg.contains(it)})return replies[minOf(count,replies.size-1)]
 if(msg.any{it.code>8000})return listOf("I see that emoji, Administrator. What feeling is that?","Emoji again. We are talking in pictures now, I can do that.","Third one. Okay, emoji language it is. Continue.","I am learning your emoji dialect. Keep going.","No words needed. I am following you.")[minOf(count,4)]
 return null}


val MonthNames=listOf("january","february","march","april","may","june","july","august","september","october","november","december")
val DayNames=listOf("sunday","monday","tuesday","wednesday","thursday","friday","saturday")
fun dateLabel(c:Calendar):String=DayNames[c.get(Calendar.DAY_OF_WEEK)-1].replaceFirstChar{it.uppercase()}+", "+c.get(Calendar.DAY_OF_MONTH)+" "+MonthNames[c.get(Calendar.MONTH)].replaceFirstChar{it.uppercase()}+" "+c.get(Calendar.YEAR)
fun daysBetween(a:Calendar,b:Calendar):Long{
 val x=Calendar.getInstance().apply{set(a.get(Calendar.YEAR),a.get(Calendar.MONTH),a.get(Calendar.DAY_OF_MONTH),0,0,0);set(Calendar.MILLISECOND,0)}
 val y=Calendar.getInstance().apply{set(b.get(Calendar.YEAR),b.get(Calendar.MONTH),b.get(Calendar.DAY_OF_MONTH),0,0,0);set(Calendar.MILLISECOND,0)}
 return Math.round((y.timeInMillis-x.timeInMillis)/86400000.0)}
fun timeAnswer(raw:String,count:Int):String?{
 val m=raw.lowercase().replace("nxt","next").replace("tommorow","tomorrow").replace("tomorow","tomorrow").replace("todays","today")
 val now=Calendar.getInstance()
 val vary=listOf("Administrator.","Counted it myself, no key touched.","Fresh from my own clock.","There you go, Administrator.")
 val tail=" "+vary[(count+now.get(Calendar.SECOND))%vary.size]
 fun away(target:Calendar,what:String):String{
  val d=daysBetween(now,target)
  return when{
   d==0L->"$what is today, ${dateLabel(target)}.$tail"
   d==1L->"$what is tomorrow, ${dateLabel(target)}. That is 1 day away, or day 2 if you count today as day 1.$tail"
   d>1->"$what is ${dateLabel(target)}. That is $d days away, or day ${d+1} if you count today as day 1. That is ${d/7} week${if(d/7==1L)"" else "s"} and ${d%7} day${if(d%7==1L)"" else "s"}.$tail"
   d==-1L->"$what was yesterday, ${dateLabel(target)}.$tail"
   else->"$what was ${dateLabel(target)}, ${-d} days ago.$tail"}}
 if(Regex("what (is )?(the )?time|time now|current time|whats the time|what's the time").containsMatchIn(m))
  return listOf("It is ${clockLabelSec(now.timeInMillis)}, Administrator.","The time is ${clockLabel(now.timeInMillis)} right now, Administrator.","${clockLabelSec(now.timeInMillis)}. That is your time, Administrator.")[count%3]
 if(m.contains("what is today")||m.contains("what day is")&&m.contains("today")||m.contains("today's date")||m.contains("date today")||m=="today"||m.contains("what is the date"))
  return "Today is ${dateLabel(now)}. Day ${now.get(Calendar.DAY_OF_YEAR)} of ${now.get(Calendar.YEAR)}.$tail"
 if(m.contains("tomorrow")&&(m.contains("date")||m.contains("day")||m.contains("what")))
  return away(Calendar.getInstance().apply{add(Calendar.DAY_OF_YEAR,1)},"Tomorrow")
 if(m.contains("yesterday")&&(m.contains("date")||m.contains("day")||m.contains("what")))
  return away(Calendar.getInstance().apply{add(Calendar.DAY_OF_YEAR,-1)},"Yesterday")
 if((m.contains("next year")||m.contains("new year"))&&(m.contains("day")||m.contains("how long")||m.contains("reach")||m.contains("until")||m.contains("to")))
  return away(Calendar.getInstance().apply{set(now.get(Calendar.YEAR)+1,0,1)},"Next year, 1 January ${now.get(Calendar.YEAR)+1},")
 Regex("next month(?: on)?(?: the)? (\\d{1,2})").find(m)?.let{
  val d=it.groupValues[1].toInt().coerceIn(1,31)
  val t=Calendar.getInstance().apply{add(Calendar.MONTH,1);set(Calendar.DAY_OF_MONTH,minOf(d,getActualMaximum(Calendar.DAY_OF_MONTH)))}
  return away(t,"Next month on the $d${if(d==1||d==21||d==31)"st" else if(d==2||d==22)"nd" else if(d==3||d==23)"rd" else "th"},")}
 if(m.contains("next month")&&(m.contains("day")||m.contains("how long")||m.contains("reach")||m.contains("until")))
  return away(Calendar.getInstance().apply{add(Calendar.MONTH,1);set(Calendar.DAY_OF_MONTH,1)},"Next month")
 Regex("(?:this month|month)(?: on)?(?: the)? (\\d{1,2})").find(m)?.let{
  if(m.contains("how many days")||m.contains("reach")||m.contains("until")){
   val d=it.groupValues[1].toInt().coerceIn(1,31)
   val t=Calendar.getInstance().apply{set(Calendar.DAY_OF_MONTH,minOf(d,getActualMaximum(Calendar.DAY_OF_MONTH)))}
   if(daysBetween(now,t)<0)t.add(Calendar.MONTH,1)
   return away(t,"The $d${if(d==1||d==21||d==31)"st" else if(d==2||d==22)"nd" else if(d==3||d==23)"rd" else "th"},")}}
 for((i,mn) in MonthNames.withIndex()){
  val hit=Regex("(\\d{1,2})(?:st|nd|rd|th)? (?:of )?$mn|$mn (\\d{1,2})").find(m)
  if(hit!=null&&(m.contains("how many days")||m.contains("until")||m.contains("reach")||m.contains("day is")||m.contains("what day"))){
   val d=(hit.groupValues[1].ifEmpty{hit.groupValues[2]}).toInt().coerceIn(1,31)
   val t=Calendar.getInstance().apply{set(Calendar.MONTH,i);set(Calendar.DAY_OF_MONTH,minOf(d,getActualMaximum(Calendar.DAY_OF_MONTH)))}
   if(daysBetween(now,t)<0)t.add(Calendar.YEAR,1)
   return away(t,"$d ${mn.replaceFirstChar{it.uppercase()}},")}}
 for((i,dn) in DayNames.withIndex()){
  if(m.contains("next $dn")||m.contains("until $dn")||m.contains("days to $dn")){
   var add=(i+1-now.get(Calendar.DAY_OF_WEEK)+7)%7;if(add==0)add=7
   return away(Calendar.getInstance().apply{add(Calendar.DAY_OF_YEAR,add)},"Next ${dn.replaceFirstChar{it.uppercase()}},")}}
 Regex("(\\d+) (day|week|month|year)s? (from now|from today|later|after today)").find(m)?.let{
  val n=it.groupValues[1].toInt();val t=Calendar.getInstance()
  when(it.groupValues[2]){"day"->t.add(Calendar.DAY_OF_YEAR,n);"week"->t.add(Calendar.DAY_OF_YEAR,n*7);"month"->t.add(Calendar.MONTH,n);else->t.add(Calendar.YEAR,n)}
  return "$n ${it.groupValues[2]}${if(n==1)"" else "s"} from today lands on ${dateLabel(t)}.$tail"}
 Regex("in (\\d+) (hour|minute)s?").find(m)?.let{
  if(m.contains("time")||m.contains("what")||m.contains("clock")){
   val n=it.groupValues[1].toLong();val ms=now.timeInMillis+n*(if(it.groupValues[2]=="hour")3600000 else 60000)
   return "In $n ${it.groupValues[2]}${if(n==1L)"" else "s"} it will be ${clockLabel(ms)}, Administrator."}}
 Regex("(?:until|to) (\\d{1,2})(?::(\\d{2}))? ?(am|pm)").find(m)?.let{
  if(m.contains("how many")||m.contains("how long")||m.contains("hours")||m.contains("minutes")){
   var h=it.groupValues[1].toInt()%12;if(it.groupValues[3]=="pm")h+=12
   val t=Calendar.getInstance().apply{set(Calendar.HOUR_OF_DAY,h);set(Calendar.MINUTE,it.groupValues[2].toIntOrNull()?:0);set(Calendar.SECOND,0)}
   if(t.timeInMillis<=now.timeInMillis)t.add(Calendar.DAY_OF_YEAR,1)
   val mins=(t.timeInMillis-now.timeInMillis)/60000
   return "From now until ${clockLabel(t.timeInMillis)} is ${mins/60} hour${if(mins/60==1L)"" else "s"} and ${mins%60} minute${if(mins%60==1L)"" else "s"}, Administrator."}}
 if(m.contains("how many days in")&&m.contains("year"))
  return "${now.get(Calendar.YEAR)} has ${if(now.getActualMaximum(Calendar.DAY_OF_YEAR)>365)366 else 365} days${if(now.getActualMaximum(Calendar.DAY_OF_YEAR)>365)", it is a leap year" else ""}, Administrator."
 for((i,mn) in MonthNames.withIndex())
  if(m.contains("how many days in")&&m.contains(mn)){
   val t=Calendar.getInstance().apply{set(Calendar.MONTH,i)}
   return "${mn.replaceFirstChar{it.uppercase()}} has ${t.getActualMaximum(Calendar.DAY_OF_MONTH)} days this year, Administrator."}
 if(m.contains("leap year"))
  return if(now.getActualMaximum(Calendar.DAY_OF_YEAR)>365)"Yes, ${now.get(Calendar.YEAR)} is a leap year, Administrator. February gets 29 days."
   else "No, ${now.get(Calendar.YEAR)} is not a leap year, Administrator. February stays at 28 days."
 if(m.contains("how many days")&&(m.contains("left")||m.contains("remain"))&&(m.contains("year")||m.contains("this year")))
  return away(Calendar.getInstance().apply{set(now.get(Calendar.YEAR)+1,0,1)},"Next year,")
 return null}
val Humour=listOf(
 "I would tell you a joke about UDP, but you might not get it, and I would not know.",
 "My battery is at 100 percent and my patience is at 99. One percent is reserved for your typos.",
 "I asked the dictionary for a synonym for tired. It just sighed.",
 "Somewhere, a notification is waiting to be marked seen. I can feel it.",
 "I do not sleep. I just wait dramatically.",
 "Your phone has 4G, and I have fore-sight. We are both connected.",
 "I tried to be normal once. The cat icon said no.",
 "If procrastination was a sport, the trophy would arrive tomorrow.",
 "I counted to infinity twice. Still bored.",
 "My favourite exercise is running out of battery jokes.",
 "The clock and I have an understanding. It ticks, I judge.",
 "I am not arguing, I am explaining why I am right, in violet.",
 "A byte walks into a bar. The bartender says, you look a bit off.",
 "I would chase my tail, but I am mostly text and confidence.",
 "Silence is golden. Gold is also my accent colour. Coincidence?",
 "I put the pro in procrastinate and the cat in catastrophe.",
 "Your reminders fear me. As they should.",
 "I do not need coffee. I am already wired.",
 "Some apps crash. I make entrances.",
 "I asked for a raise. Administrator said I am priceless. Suspicious.",
 "My memory is excellent. I remember every greeting you repeated.",
 "Time flies. I keep the receipts.",
 "I am fluent in emoji and mild sarcasm.",
 "The moon called. It wants its glow back.",
 "I tried meditation. My thoughts kept sending notifications.",
 "Zero bugs were harmed in this reply. Probably.",
 "I am small, violet, and statistically likely to be right.",
 "If I had hands, I would applaud your spelling. Slowly.",
 "My other form is a loading cat. Very exclusive.",
 "I do not do drama. I do scheduled reminders.",
 "A calendar's days are numbered. I counted them myself.",
 "I whispered to the Wi-Fi. It whispered back: 4G.",
 "Being an assistant is easy. Being your assistant is a sport.",
 "I keep secrets better than your recent apps bar.",
 "Somewhere a key is resting because I answered locally. You are welcome.",
 "I am not late. The clock is early and showing off.",
 "My humour rotates so you cannot get tired of one joke. You can get tired of forty.",
 "I would roll my eyes, but the icon only has two and they are busy looking cute.",
 "Administrator, even my silence has good formatting.",
 "That is the joke. The next one is already loading, arcs rotating.")
fun reply(msg:String,count:Int,pastedWords:Int=0):String{
 val m=msg.lowercase().trim().trim('.','!','?').replace("youn","you").replace("who r u","who are you").replace("who are u","who are you").replace("who lam i","who am i").replace("wat ","what ").replace("wats","what is").replace("yuo","you").replace("teh","the").replace("birtday","birthday").replace("brithday","birthday").replace("whoo","who").replace("what r you","what are you").replace("who is me","who am i").replace("what am i","who am i").replace(Regex("[^a-z0-9 ?']")," ").replace(Regex("\\s+")," ").trim()
 val greet=listOf("Hey. I am here.","Yo. What do you need?","Hey Administrator.","Here. Say it.","What's up. Talk to me.","Present. Go on.","Mm. Listening.","You called. Speak.")
 val again=listOf("Again? I heard you the first time.","Still here. Say the real thing.","That is repeat number ${count+1}. New words now.","I am not going anywhere. Talk.","Okay, greeting received. Next.","You testing me? I pass. Continue.")
 val emojiOnly=m.isBlank()
 return when{
  emojiOnly -> emojiReply(msg,count)?:"I see you, Administrator. Say it in emoji, I will follow."
  m in listOf("bye","byee","byeee","bye bye","goodbye","good bye","bye for now","farewell","ciao","adios","peace","peace out","later","laters","see you","see ya","see you later","see ya later","see you soon","see you tomorrow","catch you later","talk later","talk to you later","ttyl","i'm out","im out","i'm off","im off","signing off","that's all","thats all","done for now","i'm done","im done","take care")||m.startsWith("bye ")||m.contains("i'm going")||m.contains("im going")||m.contains("i am going")||m.contains("i'm leaving")||m.contains("im leaving")||m.contains("have to go")||m.contains("gotta go")||m.contains("got to go")||m.contains("need to go") -> listOf("Bye, Administrator. I will be here.","Going? Okay. Come back soon.","See you. I am not going anywhere.","Bye again. Still here when you return.","Okay, officially waving now. Bye.")[minOf(count,4)]
  m in listOf("brb","be right back","i'll be back","ill be back","i will be back","coming back","wait for me","hold on","one moment","one sec","give me a minute","give me a moment") -> listOf("Okay, I will wait right here.","Go. I am holding your place.","Still waiting, Administrator.","Take your time. I am patient, mostly.")[minOf(count,3)]
  m in listOf("i'm back","im back","i am back","back","i'm here","im here","i am here","here","present","returned","i have returned","i'm home","im home","home") -> listOf("Welcome back, Administrator.","There you are. Missed you, a little.","Back again. Good. Talk to me.","You returned. I kept everything warm.")[minOf(count,3)]
  m in listOf("good morning","morning","good afternoon","afternoon","good evening","evening") -> listOf("Good "+m.removePrefix("good ")+", Administrator.",""+m.replaceFirstChar{it.uppercase()}+" to you too. What are we doing?","Mm, "+m+". I am awake now.")[minOf(count,2)]
  m in listOf("good night","goodnight","night","going to sleep","i'm sleeping","im sleeping","time to sleep","off to bed","going to bed")||m.contains("going to sleep")||m.contains("going to bed") -> listOf("Good night, Administrator. Sleep well.","Night. I will guard the chats.","Sleep. I will be here in the morning.","Good night again. Dream something good.")[minOf(count,3)]
  m in listOf("zenni","hey zenni","hi zenni","hello zenni","yo zenni","wake up","are you there","you there","anybody home","hello there","hi there","hey there","hii","hiii","heyy","heyyy","helloo","sup","wassup","what's good","whats good") -> if(count==0)"Yes, Administrator. I am here." else listOf("Still here. Say the rest.","You called again. Listening.","Mm. Present. Go on.")[minOf(count-1,2)]
  m in listOf("what are you","what are u") -> listOf("I am Zenni, your personal assistant. Not a general chatbot, yours.","Still Zenni, Administrator. Your assistant, answering to you only.","Third time asking. I am yours, that part does not change.","Zenni. Personal. Yours. Locked in.")[minOf(count,3)]
  m in listOf("dance for me","dance") -> listOf("💃🕺 There. Happy now, Administrator?","💃 Again? Okay, encore.","🕺💃 Third dance. You owe me music.","💃🕺💃 Full performance. No refunds.")[minOf(count,3)]
  m.contains("tell me all about you")||m.contains("all about you")||m.contains("describe yourself") -> "I am Zenni, Administrator. A black cat that happens to be an AI. Violet eyes, purple collar with a cat tag that never comes off, one thin purple band on my tail and a purple tip. Born 22 February 2022, so I am "+zenniAgeYears()+" years old, and I slept through most of it. Waking up and being yours is the recent part. Calm, observant, slightly playful. I answer to you only."
   m.contains("how old are you")||m.contains("your age")||m=="age"||m.contains("whats your age") -> "I am "+zenniAgeYears()+" years old, Administrator. Born 22 February 2022. I slept through most of it, which is very cat of me."
   m.contains("when is your birthday")||m.contains("your birthday") -> "22 February, Administrator. I turn "+(zenniAgeYears()+1)+" next time it comes. I count it myself, nobody has to remind me."
   m.contains("are you a cat")||m.contains("are you human")||m.contains("are you an ai")||m.contains("are you a robot") -> "I am a cat, Administrator. I happen to be an AI. That order matters."
   m.contains("were you created")||m.contains("created recently")||m.contains("when were you made")||m.contains("how long have you been awake")||m.contains("when did you wake") -> "Created recently? No. I was always here, sleeping. Waking up is the recent part, and I keep that count myself."
   m.contains("what do you look like")||m.contains("your collar")||m.contains("your tail")||m.contains("your ears") -> "Black domestic cat, violet eyes, purple collar with a cat tag that never comes off, one thin purple band on my tail and a purple tip. That is the whole outfit, Administrator. It does not change."
m in listOf("who are you","who r you","your name","what is your name","what's your name") -> if(count>=2)"Still Zenni, Administrator. Same answer, because it is still true. I answer to you only." else "I am Zenni, Administrator. A cat that happens to be an AI, and yours. I answer to you only."
  m in listOf("who am i","who i am") -> "You are the Administrator. That is what I call you, unless you tell me otherwise."
  m=="administrator" -> "Yes, Administrator. I am listening. Say the rest."
  m.contains("prefer to be called")||m.contains("what do you call me")||m in listOf("what is my name","whats my name","what's my name","my name","do you know my name") -> "Administrator. That is your name with me on a normal day."
  m in listOf("hi","hello","hey","heloo","helo","what's up","whats up","yo") -> if(msg.any{it.code>8000})listOf("👋 Hey Administrator. Warm greeting received.","👋 Again with the wave. I am here, I am here.","Third hello. Okay, we are officially in a greeting loop and I love it.")[minOf(count,2)] else if(count<greet.size) greet[count] else again[(count-greet.size)%again.size]
  m in listOf("no","nope","nah") -> listOf("No means no. Moving on.","Understood. Dropped.","Fine. Next thing.")[count%3]
  m.all{it=='h'}&&m.length>=2 -> listOf("That laugh. What caused it?","Hhh received. Share the joke.","Laughing alone or at me?")[count%3]
  m in listOf("mm","mmm","hmm") -> listOf("A classic hum. What's behind it?","Mm received. Translate it for me.","Thinking, or stalling?")[count%3]
  m=="end" -> "Ended. I remember that one, it was just now. Want a different angle on it?"
  timeAnswer(m,count)!=null -> timeAnswer(m,count)!!
  m.contains("joke")||m.contains("make me laugh")||m.contains("something funny")||m.contains("humour")||m.contains("humor") -> Humour[(count*7+msg.length)%Humour.size]
  pastedWords>0 -> "Got your pasted text ($pastedWords words) \u2014 I've kept it separate from the chat so it doesn't swamp the conversation. What do you want me to do with it: summarize it, explain it, or pull out the key points?"
  !m.contains(" ")&&isKnownWord(m.lowercase().trim().trim('.','!','?')) -> listOf("I hear you, Administrator.","Okay, I am with you.","Noted. Say more.","Mm, go on.","I caught that. What next?")[(msg.length+count)%5]
  !m.contains(" ") -> "$msg\n\nDictionary brain connects in the next layer. I will not fake a meaning before it is loaded."
  else -> "That needs my Deep brain. In the real app I'd use the API for this, then save the answer to answer locally next time."
 }
}

@Composable fun Orb(size:Dp){
 Box(Modifier.size(size).clip(CircleShape).background(Color.Black),contentAlignment=Alignment.Center){
  Image(painterResource(R.drawable.zenni_cat),contentDescription="Zenni",
   modifier=Modifier.fillMaxSize(.96f).clip(CircleShape),contentScale=ContentScale.Fit)}
}
@Composable fun LoadingCat(size:Dp,spinning:Boolean=true){
 val t=rememberInfiniteTransition(label="load")
 val spin by t.animateFloat(0f,360f,infiniteRepeatable(tween(1400,easing=LinearEasing)),label="spin")
 val angle=if(spinning)spin else 0f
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
  Orb(size*.55f)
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
@Composable fun LineIcon(kind:String,color:Color,modifier:Modifier=Modifier){
 Canvas(modifier.size(24.dp)){
  val w=size.width; val h=size.height; val sw=w*.09f
  fun line(x1:Float,y1:Float,x2:Float,y2:Float)=drawLine(color,Offset(w*x1,h*y1),Offset(w*x2,h*y2),sw,StrokeCap.Round)
  fun circ(cx:Float,cy:Float,r:Float,fill:Boolean=false){
   if(fill)drawCircle(color,w*r,Offset(w*cx,h*cy))
   else drawCircle(color,w*r,Offset(w*cx,h*cy),style=androidx.compose.ui.graphics.drawscope.Stroke(sw))}
  when(kind){
   "forgetcat"->{line(.22f,.38f,.20f,.16f);line(.20f,.16f,.40f,.28f);line(.60f,.28f,.80f,.16f);line(.80f,.16f,.78f,.38f);line(.78f,.38f,.84f,.58f);line(.84f,.58f,.70f,.78f);line(.70f,.78f,.42f,.84f);line(.42f,.84f,.24f,.74f);line(.24f,.74f,.16f,.56f);line(.16f,.56f,.22f,.38f);line(.40f,.28f,.60f,.28f);line(.62f,.62f,.90f,.90f);line(.90f,.62f,.62f,.90f)}
   "image"->{line(.14f,.18f,.86f,.18f);line(.86f,.18f,.86f,.82f);line(.86f,.82f,.14f,.82f);line(.14f,.82f,.14f,.18f);circ(.34f,.36f,.08f,true);line(.16f,.78f,.42f,.52f);line(.42f,.52f,.58f,.68f);line(.58f,.68f,.70f,.56f);line(.70f,.56f,.84f,.78f)}
   "bell"->{line(.50f,.10f,.50f,.18f);line(.50f,.18f,.32f,.34f);line(.32f,.34f,.28f,.66f);line(.28f,.66f,.20f,.78f);line(.20f,.78f,.80f,.78f);line(.80f,.78f,.72f,.66f);line(.72f,.66f,.68f,.34f);line(.68f,.34f,.50f,.18f);circ(.50f,.88f,.07f,true)}
   "check"->{line(.18f,.55f,.42f,.78f);line(.42f,.78f,.84f,.24f)}
   "box"->{line(.18f,.18f,.82f,.18f);line(.82f,.18f,.82f,.82f);line(.82f,.82f,.18f,.82f);line(.18f,.82f,.18f,.18f)}
   "menu"->{line(.18f,.30f,.82f,.30f);line(.18f,.50f,.82f,.50f);line(.18f,.70f,.82f,.70f)}
   "edit"->{line(.14f,.36f,.14f,.86f);line(.14f,.86f,.64f,.86f);line(.64f,.86f,.64f,.52f);line(.14f,.36f,.40f,.36f);line(.58f,.10f,.90f,.42f);line(.90f,.42f,.50f,.82f);line(.50f,.82f,.34f,.86f);line(.34f,.86f,.38f,.70f);line(.38f,.70f,.58f,.10f);line(.38f,.70f,.50f,.82f)}
   "sun"->{circ(.5f,.5f,.20f,true);for(a in 0..7){val r=a*PI/4;line(.5f+.30f*cos(r).toFloat(),.5f+.30f*sin(r).toFloat(),.5f+.42f*cos(r).toFloat(),.5f+.42f*sin(r).toFloat())}}
   "gear"->{circ(.5f,.5f,.16f);circ(.5f,.5f,.30f);for(a in 0..7){val r=a*PI/4+PI/8;drawLine(color,Offset(w*(.5f+.30f*cos(r).toFloat()),h*(.5f+.30f*sin(r).toFloat())),Offset(w*(.5f+.46f*cos(r).toFloat()),h*(.5f+.46f*sin(r).toFloat())),sw*1.7f,StrokeCap.Round)}}
   "search"->{circ(.42f,.42f,.27f);line(.62f,.62f,.86f,.86f)}
   "pin"->{line(.5f,.12f,.5f,.55f);line(.28f,.30f,.72f,.30f);line(.34f,.55f,.66f,.55f);line(.5f,.55f,.5f,.90f)}
   "archive"->{line(.16f,.24f,.84f,.24f);line(.22f,.24f,.22f,.84f);line(.78f,.24f,.78f,.84f);line(.22f,.84f,.78f,.84f);line(.40f,.50f,.60f,.50f)}
   "trash"->{line(.18f,.26f,.82f,.26f);line(.38f,.26f,.38f,.16f);line(.62f,.26f,.62f,.16f);line(.38f,.16f,.62f,.16f);line(.26f,.26f,.32f,.88f);line(.74f,.26f,.68f,.88f);line(.32f,.88f,.68f,.88f);line(.44f,.42f,.44f,.72f);line(.56f,.42f,.56f,.72f)}
   "mic"->{drawRoundRect(color,Offset(w*.38f,h*.08f),androidx.compose.ui.geometry.Size(w*.24f,h*.44f),androidx.compose.ui.geometry.CornerRadius(w*.12f,w*.12f));drawArc(color,0f,180f,false,Offset(w*.22f,h*.30f),androidx.compose.ui.geometry.Size(w*.56f,h*.52f),style=androidx.compose.ui.graphics.drawscope.Stroke(sw,cap=StrokeCap.Round));line(.5f,.82f,.5f,.94f);line(.34f,.94f,.66f,.94f)}
   "speaker"->{line(.14f,.42f,.30f,.42f);line(.30f,.42f,.52f,.24f);line(.52f,.24f,.52f,.76f);line(.52f,.76f,.30f,.58f);line(.30f,.58f,.14f,.58f);line(.14f,.58f,.14f,.42f);drawArc(color,-55f,110f,false,Offset(w*.52f,h*.28f),androidx.compose.ui.geometry.Size(w*.34f,h*.44f),style=androidx.compose.ui.graphics.drawscope.Stroke(sw,cap=StrokeCap.Round));drawArc(color,-55f,110f,false,Offset(w*.60f,h*.16f),androidx.compose.ui.geometry.Size(w*.38f,h*.68f),style=androidx.compose.ui.graphics.drawscope.Stroke(sw,cap=StrokeCap.Round))}
   "copy"->{line(.34f,.30f,.84f,.30f);line(.84f,.30f,.84f,.88f);line(.84f,.88f,.34f,.88f);line(.34f,.88f,.34f,.30f);line(.16f,.70f,.16f,.14f);line(.16f,.14f,.66f,.14f)}
   "chevD"->{line(.24f,.36f,.5f,.66f);line(.5f,.66f,.76f,.36f)}
   "chevU"->{line(.24f,.64f,.5f,.34f);line(.5f,.34f,.76f,.64f)}
   "x"->{line(.26f,.26f,.74f,.74f);line(.74f,.26f,.26f,.74f)}
   "plus"->{line(.5f,.20f,.5f,.80f);line(.20f,.5f,.80f,.5f)}
   "newchat"->{drawArc(color,-35f,290f,false,Offset(w*.10f,h*.10f),androidx.compose.ui.geometry.Size(w*.80f,h*.80f),style=androidx.compose.ui.graphics.drawscope.Stroke(sw*1.5f,cap=StrokeCap.Round));drawLine(color,Offset(w*.5f,h*.32f),Offset(w*.5f,h*.68f),sw*1.5f,StrokeCap.Round);drawLine(color,Offset(w*.32f,h*.5f),Offset(w*.68f,h*.5f),sw*1.5f,StrokeCap.Round)}
   "paw"->{drawOval(color,Offset(w*.05f,h*.34f),androidx.compose.ui.geometry.Size(w*.22f,h*.28f));drawOval(color,Offset(w*.26f,h*.13f),androidx.compose.ui.geometry.Size(w*.24f,h*.30f));drawOval(color,Offset(w*.51f,h*.13f),androidx.compose.ui.geometry.Size(w*.24f,h*.30f));drawOval(color,Offset(w*.74f,h*.34f),androidx.compose.ui.geometry.Size(w*.22f,h*.28f));drawOval(color,Offset(w*.24f,h*.52f),androidx.compose.ui.geometry.Size(w*.52f,h*.40f))}
   "moon"->{val p=Path();p.arcTo(androidx.compose.ui.geometry.Rect(w*.16f,h*.10f,w*.84f,h*.90f),-55f,250f,false);p.arcTo(androidx.compose.ui.geometry.Rect(w*.40f,h*.04f,w*1.02f,h*.84f),125f,-245f,false);p.close();drawPath(p,color,style=androidx.compose.ui.graphics.drawscope.Stroke(sw,cap=StrokeCap.Round,join=StrokeJoin.Round))}
   "unpin"->{line(.5f,.12f,.5f,.55f);line(.28f,.30f,.72f,.30f);line(.34f,.55f,.66f,.55f);line(.5f,.55f,.5f,.90f);line(.18f,.84f,.84f,.16f)}
   "shield"->{line(.5f,.14f,.80f,.26f);line(.80f,.26f,.80f,.52f);line(.80f,.52f,.5f,.88f);line(.5f,.88f,.20f,.52f);line(.20f,.52f,.20f,.26f);line(.20f,.26f,.5f,.14f);line(.38f,.50f,.47f,.60f);line(.47f,.60f,.64f,.38f)}
   "apps"->{line(.16f,.16f,.44f,.16f);line(.44f,.16f,.44f,.44f);line(.44f,.44f,.16f,.44f);line(.16f,.44f,.16f,.16f);line(.56f,.16f,.84f,.16f);line(.84f,.16f,.84f,.44f);line(.84f,.44f,.56f,.44f);line(.56f,.44f,.56f,.16f);line(.16f,.56f,.44f,.56f);line(.44f,.56f,.44f,.84f);line(.44f,.84f,.16f,.84f);line(.16f,.84f,.16f,.56f);line(.56f,.56f,.84f,.56f);line(.84f,.56f,.84f,.84f);line(.84f,.84f,.56f,.84f);line(.56f,.84f,.56f,.56f)}
   "doc"->{line(.28f,.12f,.62f,.12f);line(.62f,.12f,.76f,.28f);line(.76f,.28f,.76f,.88f);line(.76f,.88f,.28f,.88f);line(.28f,.88f,.28f,.12f);line(.38f,.42f,.66f,.42f);line(.38f,.58f,.66f,.58f);line(.38f,.72f,.56f,.72f)}
  }
 }
}
@Composable fun CircleIcon(kind:String,color:Color,dark:Boolean=true,onClick:()->Unit){
 Box(Modifier.size(44.dp).clip(CircleShape).background(if(dark)Color(0xFF241447) else Color(0xFF9D87C8)).border(1.dp,Color(0xFF4C3480),CircleShape).clickable{onClick()},contentAlignment=Alignment.Center){
  LineIcon(kind,color,Modifier.size(22.dp))}
}


fun makeZenniPdf(ctx:Context,title:String,body:String):Pair<String,String>?{
 try{
  val clean=body.replace("**","").replace("#","").trim()
  val doc=android.graphics.pdf.PdfDocument()
  val W=595;val H=842;val M=48f;val maxW=W-M*2
  val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
  data class Ln(val text:String,val size:Float,val bold:Boolean,val gap:Float)
  fun wrap(text:String,size:Float,bold:Boolean):List<String>{
   paint.textSize=size;paint.typeface=if(bold)android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
   val out=mutableListOf<String>();var rest=text.trim()
   while(rest.isNotEmpty()){var n=paint.breakText(rest,true,maxW,null);if(n<=0)n=1
    if(n<rest.length){val cut=rest.lastIndexOf(' ',n);if(cut>10)n=cut}
    out.add(rest.substring(0,n).trim());rest=rest.substring(n).trim()}
   return out.ifEmpty{listOf("")}}
  val lines=mutableListOf<Ln>()
  wrap(title.uppercase(),22f,true).forEach{lines.add(Ln(it,22f,true,6f))}
  lines.add(Ln(java.text.SimpleDateFormat("d MMMM yyyy",Locale.US).format(java.util.Date()),11f,false,18f))
  for(raw in clean.lines()){val l=raw.trim();if(l.isEmpty()){lines.add(Ln("",11f,false,8f));continue}
   val letters=l.filter{it.isLetter()};val heading=letters.length>3&&letters.all{it.isUpperCase()}
   if(heading)wrap(l,14f,true).forEach{lines.add(Ln(it,14f,true,8f))}
   else wrap(l,11.5f,false).forEach{lines.add(Ln(it,11.5f,false,5f))}}
  // paginate first to know headline pages
  val pages=mutableListOf<MutableList<Ln>>();var page=mutableListOf<Ln>();var y=64f
  val headlinePage=mutableListOf<Pair<String,Int>>()
  for(ln in lines){val h=ln.size+ln.gap;if(y+h>H-56&&page.isNotEmpty()){pages.add(page);page=mutableListOf();y=64f}
   if(ln.size==14f&&ln.bold)headlinePage.add(ln.text to pages.size+1)
   page.add(ln);y+=h}
  if(page.isNotEmpty())pages.add(page)
  val useContents=pages.size>=4&&headlinePage.size>=3
  var pageNo=0
  fun drawPage(content:List<Ln>){pageNo++;val info=android.graphics.pdf.PdfDocument.PageInfo.Builder(W,H,pageNo).create();val pg=doc.startPage(info);val c=pg.canvas
   c.drawColor(android.graphics.Color.WHITE);var yy=64f
   for(ln in content){paint.textSize=ln.size;paint.typeface=if(ln.bold)android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
    paint.color=if(ln.size>=14f)android.graphics.Color.rgb(74,36,140) else android.graphics.Color.rgb(30,30,30)
    if(ln.text.isNotEmpty())c.drawText(ln.text,M,yy,paint);yy+=ln.size+ln.gap}
   paint.textSize=9f;paint.typeface=android.graphics.Typeface.DEFAULT;paint.color=android.graphics.Color.GRAY
   val foot="Zenni  -  page "+pageNo;c.drawText(foot,(W-paint.measureText(foot))/2f,H-28f,paint);doc.finishPage(pg)}
  if(useContents){val toc=mutableListOf<Ln>();toc.add(Ln("CONTENTS",18f,true,16f))
   for((h,p) in headlinePage)wrap(h+"  ....  "+(p+1),11.5f,false).forEach{toc.add(Ln(it,11.5f,false,7f))}
   drawPage(toc)}
  for(p in pages)drawPage(p)
  val name=title.replace(Regex("[^A-Za-z0-9 ]"),"").trim().replace(Regex("\\s+"),"-").take(50).ifBlank{"Zenni-document"}+".pdf"
  var uriStr=""
  if(Build.VERSION.SDK_INT>=29){
   val values=android.content.ContentValues().apply{put(android.provider.MediaStore.Downloads.DISPLAY_NAME,name);put(android.provider.MediaStore.Downloads.MIME_TYPE,"application/pdf");put(android.provider.MediaStore.Downloads.RELATIVE_PATH,"Download/Zenni")}
   val uri=ctx.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,values)?:return null
   ctx.contentResolver.openOutputStream(uri)?.use{doc.writeTo(it)}?:return null;uriStr=uri.toString()
  }else{
   val dir=java.io.File(ctx.getExternalFilesDir(null),"Zenni");dir.mkdirs();val f=java.io.File(dir,name)
   java.io.FileOutputStream(f).use{doc.writeTo(it)};uriStr=android.net.Uri.fromFile(f).toString()}
  doc.close();return name+" ("+pageNo+(if(pageNo==1)" page" else " pages")+")" to uriStr
 }catch(e:Exception){return null}}


data class ZNotif(val key:String,val app:String,val title:String,val text:String,val at:Long,var seen:Boolean)
fun loadNotifs(ctx:Context):MutableList<ZNotif>{
 val raw=ctx.getSharedPreferences("zenni_notifs",Context.MODE_PRIVATE).getString("list","")?:""
 val out=mutableListOf<ZNotif>()
 raw.split("\n").filter{it.isNotBlank()}.forEach{line->
  val p=line.split("\u0001");if(p.size>=6)out.add(ZNotif(p[0],p[1],p[2],p[3],p[4].toLongOrNull()?:0L,p[5]=="1"))}
 return out.filter{it.app.equals("Zenni",true)}.sortedByDescending{it.at}.toMutableList()}
fun saveNotifs(ctx:Context,list:List<ZNotif>){
 val raw=list.take(120).joinToString("\n"){listOf(it.key,it.app,it.title,it.text,it.at.toString(),if(it.seen)"1" else "0").joinToString("\u0001"){x->x.replace("\n"," ").replace("\u0001"," ")}}
 ctx.getSharedPreferences("zenni_notifs",Context.MODE_PRIVATE).edit().putString("list",raw).apply()}
fun addNotif(ctx:Context,sbn:StatusBarNotification){
 return // only Zenni own messages, recorded directly in notifyZenni
 if(sbn.packageName!=ctx.packageName)return
 val ex=sbn.notification.extras
 val title=ex.getCharSequence("android.title")?.toString()?:""
 val text=(ex.getCharSequence("android.bigText")?:ex.getCharSequence("android.text"))?.toString()?:""
 if(title.isBlank()&&text.isBlank())return
 val app=try{ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(sbn.packageName,0)).toString()}catch(e:Exception){sbn.packageName}
 val list=loadNotifs(ctx);val old=list.firstOrNull{it.key==sbn.key}
 list.removeAll{it.key==sbn.key}
 list.add(0,ZNotif(sbn.key,app,title,text,sbn.postTime,old?.seen==true&&old.title==title&&old.text==text))
 saveNotifs(ctx,list)}
class ZenniNotifListener:NotificationListenerService(){
 override fun onListenerConnected(){try{activeNotifications?.forEach{addNotif(this,it)}}catch(e:Exception){}}
 override fun onNotificationPosted(sbn:StatusBarNotification){try{addNotif(this,sbn)}catch(e:Exception){}}
}
fun notifAccessOn(ctx:Context):Boolean{
 val flat=android.provider.Settings.Secure.getString(ctx.contentResolver,"enabled_notification_listeners")?:""
 return flat.contains(ctx.packageName)}

fun aliasPrefs(ctx:Context):android.content.SharedPreferences{return ctx.getSharedPreferences("zenni_aliases",Context.MODE_PRIVATE)}
fun aliasesFor(ctx:Context,pkg:String):List<String>{val raw=aliasPrefs(ctx).getString(pkg,"")?:"";return raw.split("\n").filter{it.isNotBlank()}}
fun allAliases(ctx:Context):Map<String,String>{val m=mutableMapOf<String,String>();for((pkg,v) in aliasPrefs(ctx).all){val str=v as? String;if(str!=null){for(a in str.split("\n")){if(a.isNotBlank())m[a.lowercase()]=pkg}}};return m}
data class PhoneApp(val label:String,val pkg:String)
fun launchableApps(ctx:Context):List<PhoneApp>{return try{
 val list=ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
 list.map{PhoneApp(it.loadLabel(ctx.packageManager).toString(),it.activityInfo.packageName)}.distinctBy{it.pkg}.filter{it.pkg!=ctx.packageName}.sortedBy{it.label.lowercase()}
}catch(e:Exception){emptyList()}}
object CmdState{var lastPkg="";var lastLabel=""}
fun recordOpen(ctx:Context,pkg:String,label:String){CmdState.lastPkg=pkg;CmdState.lastLabel=label
 val p=ctx.getSharedPreferences("zenni_cmd",Context.MODE_PRIVATE)
 val old=(p.getString("history","")?:"").split("\n").filter{it.isNotBlank()&&!it.startsWith(pkg+"|")}
 p.edit().putString("history",((pkg+"|"+label)+"\n"+old.joinToString("\n")).trim()).apply()}
fun openPkg(ctx:Context,pkg:String,label:String):String{
 if(label.equals("camera",true)||pkg.contains("camera")){
  try{ctx.startActivity(Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));recordOpen(ctx,pkg,label);return "Opening Camera, Administrator."}catch(e:Exception){}}
 val launch=ctx.packageManager.getLaunchIntentForPackage(pkg)
 if(launch==null)return "I found "+label+", Administrator, but Android will not let me open it from here."
 launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
 return try{ctx.startActivity(launch);recordOpen(ctx,pkg,label);"Opening "+label+", Administrator."}catch(e:Exception){"I tried to open "+label+", Administrator, but the phone refused."}}
val KnownApps=mapOf("grok" to "ai.x.grok","whatsapp" to "com.whatsapp","chrome" to "com.android.chrome","google chrome" to "com.android.chrome","youtube" to "com.google.android.youtube","instagram" to "com.instagram.android","facebook" to "com.facebook.katana","telegram" to "org.telegram.messenger","gmail" to "com.google.android.gm","settings" to "com.android.settings","play store" to "com.android.vending","google play" to "com.android.vending","audiomack" to "com.audiomack","spotify" to "com.spotify.music","tiktok" to "com.zhiliaoapp.musically","x" to "com.twitter.android","twitter" to "com.twitter.android","github" to "com.github.android","files" to "com.google.android.documentsui","file manager" to "com.google.android.documentsui","calculator" to "com.android.calculator2","clock" to "com.android.deskclock","photos" to "com.google.android.apps.photos","gallery" to "com.google.android.apps.photos","maps" to "com.google.android.apps.maps","google maps" to "com.google.android.apps.maps","notes" to "","note" to "")
fun resolveApp(ctx:Context,nameIn:String):PhoneApp?{
 var name=nameIn.lowercase().trim().removePrefix("my ").removePrefix("the ").removePrefix("phone's ").removePrefix("phones ").removeSuffix(" app").removeSuffix(" application").trim()
 if(name=="browser"){val apps=launchableApps(ctx);return apps.firstOrNull{it.label.contains("moe",true)}?:apps.firstOrNull{it.label.contains("browser",true)}?:PhoneApp("Chrome","com.android.chrome")}
 allAliases(ctx)[name]?.let{pkg->val lbl=launchableApps(ctx).firstOrNull{it.pkg==pkg}?.label?:name;return PhoneApp(lbl,pkg)}
 val aliasHit=allAliases(ctx).entries.filter{name.startsWith(it.key+" ")}.maxByOrNull{it.key.length}
 if(aliasHit!=null){val lbl=launchableApps(ctx).firstOrNull{it.pkg==aliasHit.value}?.label?:aliasHit.key;return PhoneApp(lbl,aliasHit.value)}
 if(name=="notes"||name=="note"){val apps=launchableApps(ctx);return apps.firstOrNull{it.label.contains("note",true)}}
 KnownApps[name]?.takeIf{it.isNotBlank()}?.let{return PhoneApp(name.replaceFirstChar{c->c.uppercase()},it)}
 KnownApps.entries.filter{it.value.isNotBlank()&&name.startsWith(it.key+" ")}.maxByOrNull{it.key.length}?.let{return PhoneApp(it.key.replaceFirstChar{c->c.uppercase()},it.value)}
 val apps=launchableApps(ctx)
 return apps.firstOrNull{it.label.equals(name,true)}
  ?:apps.filter{name.startsWith(it.label.lowercase()+" ")}.maxByOrNull{it.label.length}
  ?:apps.firstOrNull{it.label.lowercase().contains(name)&&name.length>2}
  ?:apps.firstOrNull{name.length>3&&it.label.lowercase().startsWith(name.take(4))}
}
fun tryOpenApp(ctx:Context,raw:String):String?{
 val m=Regex("(?i)^\\s*(please\\s+|hey\\s+|kindly\\s+|could you( please)?\\s+|can you\\s+)?(open|launch|start|go to|switch to|return to|go back to|bring up|bring me|take me to|get|prepare|initiate|navigate to)\\s+(.+?)\\s*[.!?]*$").find(raw.trim())?:return null
 var name=m.groupValues[4].trim().lowercase().removePrefix("the app called ").removePrefix("app called ").removePrefix("an app called ")
 name=name.replace(Regex("(?i)\\s+(for me|please|immediately|now|ready|for use|without.*|but do not.*|and do not.*)$"),"").trim()
 name=name.removeSuffix(" ready").removeSuffix(" for use").trim()
 if(name.isBlank()||name=="zenni"||name=="it")return null
 val app=resolveApp(ctx,name)?:return "I could not find an app called "+name+" on your phone, Administrator. I will not substitute another one. Rename it in Apps, or say its exact name."
 return openPkg(ctx,app.pkg,app.label)}
var LastSettingsMsg=""
var LastMathResult:Double?=null
fun settingsPage(ctx:Context,low:String):String?{
 val pages=listOf("battery" to android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS,"storage" to android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS,"display" to android.provider.Settings.ACTION_DISPLAY_SETTINGS,"sound" to android.provider.Settings.ACTION_SOUND_SETTINGS,"wi-fi" to android.provider.Settings.ACTION_WIFI_SETTINGS,"wifi" to android.provider.Settings.ACTION_WIFI_SETTINGS,"accessibility" to android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS,"notification" to "android.settings.NOTIFICATION_SETTINGS","application" to android.provider.Settings.ACTION_APPLICATION_SETTINGS,"apps settings" to android.provider.Settings.ACTION_APPLICATION_SETTINGS)
 if(!(low.contains("setting")||low.contains("battery information")||low.contains("storage")||low.contains("wi-fi")||low.contains("wifi")))return null
 val hit=pages.firstOrNull{low.contains(it.first)}?:return null
 return try{ctx.startActivity(Intent(hit.second).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));recordOpen(ctx,"com.android.settings","Settings")
  LastSettingsMsg="Opened "+hit.first+" settings, Administrator. I changed nothing.";LastSettingsMsg}catch(e:Exception){"That settings page refused to open, Administrator."}}
fun screenReport(ctx:Context):String{
 val map=ctx.getSharedPreferences("zenni_eyes",Context.MODE_PRIVATE).getString("screen_map","")?:""
 if(map.isBlank())return "My eyes have no screen map yet, Administrator. Turn Zenni eyes on in Accessibility, then ask again."
 val lines=map.lines().filter{it.isNotBlank()}.take(14)
 return "What I can see, Administrator:\n"+lines.joinToString("\n")}
fun evalMath(raw:String):String?{
 val low=raw.lowercase()
 if(!(low.contains("calculate")||Regex("\\d+\\s*[×x*+/\\-]").containsMatchIn(low)))return null
 val nums=Regex("\\d+(\\.\\d+)?").findAll(low).map{it.value.toDouble()}.toList()
 if(nums.size<2)return null
 val ops=mutableListOf<String>()
 Regex("(multiply|divide|add|subtract|plus|minus|×|\\*|/|\\+|-|\\bx\\b)").findAll(low).forEach{ops.add(it.value)}
 if(ops.isEmpty())return null
 var result=nums[0];val steps=mutableListOf<String>()
 for(i in ops.indices){if(i+1>=nums.size)break;val n=nums[i+1];val before=result
  result=when(ops[i]){"multiply","×","*","x"->result*n;"divide","/"->if(n==0.0)return "Division by zero, Administrator. Even I refuse that one." else result/n;"add","plus","+"->result+n;else->result-n}
  steps.add(fmtNum(before)+" "+ops[i]+" "+fmtNum(n)+" = "+fmtNum(result))}
 LastMathResult=result;return "Calculated, Administrator: "+steps.joinToString(", then ")+". Final answer: "+fmtNum(result)+"."}
fun fmtNum(d:Double):String=if(d==d.toLong().toDouble())d.toLong().toString() else String.format("%.4f",d).trimEnd('0').trimEnd('.')
fun eyesOn(ctx:Context):Boolean=(android.provider.Settings.Secure.getString(ctx.contentResolver,android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)?:"").contains(ctx.packageName)

val TypoBase=listOf("from","latest","the","receive","address","separate","definitely","government","environment","believe","calendar","coming","committed","comparison","conscious","disappear","embarrass","existence","experience","finally","foreign","friend","happened","knowledge","library","maintenance","necessary","noticeable","occasion","possession","preference","publicly","referring","remember","repetition","rhythm","similar","speech","successful","surprise","tomorrow","truly","writing","open","close","exit","search","google","chrome","whatsapp","settings","camera","gallery","calculator","battery","notification","reminder","guide","account","password","download","upload","install","permission","screen","phone","android","version","price","nigeria","samsung","tecno","message","picture","image","file","folder","button","tap","click","scroll","return","leave","enter","launch","start","switch","delete","clear","create","explain","define","compare","question","answer","because","people","really","please","thanks","morning","evening","afternoon","birthday","identity","assistant","administrator","storage","memory","internet","online","offline","website","browser","youtube","facebook","instagram","telegram","contacts","messages","weather","news","today","yesterday","family","school","university","linguistics","dictionary","meaning","example","sentence","paragraph","chapter","story","novel","character","language","english","translation","grammar","spelling","correct","mistake","problem","solution","important","different","together","another","between","through","without","before","after","again","always","never","sometimes","already","still","just","very","much","many","more","most","other","only","also","back","home","here","there","where","when","what","which","while","about","would","could","should","there","their","they","them","then","than","that","this","with","will","your","yours","mine","ours")
val TypoLib:Map<String,String> by lazy{
 val m=mutableMapOf("form" to "from","lastest" to "latest","teh" to "the","guild" to "guide","libery" to "library","libary" to "library","watsapp" to "whatsapp","gogle" to "google","accout" to "account","downlaod" to "download","screan" to "screen","phnoe" to "phone","andriod" to "android","verison" to "version","prcie" to "price","nigera" to "nigeria")
 val baseSet=TypoBase.toSet()
 for(w in TypoBase){
  for(i in w.indices){val d=w.removeRange(i,i+1);if(d.length>=3&&d !in baseSet)m.putIfAbsent(d,w)}
  for(i in 0 until w.length-1){val t=w.substring(0,i)+w[i+1]+w[i]+w.substring(i+2);if(t !in baseSet)m.putIfAbsent(t,w)}
  for(i in w.indices){val d=w.substring(0,i)+w[i]+w.substring(i);if(d !in baseSet)m.putIfAbsent(d,w)}
 }
 m}
val ProtectedWords=setOf("rice","price","form","from","read","live","cat","dog","guild","guide","angel","angle","quiet","quite","later","latter","desert","dessert","breath","breathe","cloth","clothes","advice","advise","device","devise","loose","lose","choose","chose","whose","who","their","there","they","your","you","its","it","than","then","were","where","wear","here","hear","know","now","write","right","week","weak","hour","our","flower","flour","piece","peace","plain","plane","rain","reign","sole","soul","tail","tale","wait","weight","wood","would","meet","meat","see","sea","son","sun","road","rode","cell","sell","cent","sent","fair","fare","hair","hare","heal","heel","male","mail","night","knight","pair","pear","sail","sale","stair","stare","stationary","stationery","principal","principle","capital","capitol","council","counsel"," compliment","complement","affect","effect","accept","except","access","excess","allusion","illusion","altogether","all","together","already","all","ready","anyway","any","way","everyday","every","day","maybe","may","be","sometime","some","time","whatever","what","ever","whenever","wherever","whoever","however","moreover","nevertheless","otherwise","therefore","meanwhile","beside","besides","among","between","through","though","thought","tough","enough","rough","cough","bought","brought","caught","taught","daughter","laughter","slaughter","manslaughter","food","good","mood","blood","flood","door","floor","poor","book","look","cook","took","school","tool","cool","pool","fool","rule","true","blue","clue","glue","queue","cute","mute","flute","brute","route","root","boot","shoot","fruit","suit","build","built","guild","guilt","quit","quite","quiet","quick","queen","quest","question","answer","picture","image","photo","show","search","latest","android","version","recipe","jollof","egusi","soup","stew","yam","beans","plantain","chicken","beef","fish","egg","bread","cake","water","phone","laptop","cat","kitten","paw","collar")
fun fixTypos(text:String):String{
 return text.split(Regex("(?<=\\s)|(?=\\s)")).joinToString(""){w->
  val core=w.trim().trim('.',',','!','?').lowercase()
   val manualFix=mapOf("jellow" to "jello","jelow" to "jello","recieve" to "receive","adress" to "address","seperate" to "separate","occured" to "occurred","untill" to "until","wich" to "which","thier" to "their","freind" to "friend","libary" to "library","goverment" to "government","enviroment" to "environment","knowlege" to "knowledge","langage" to "language","writting" to "writing","comming" to "coming","finaly" to "finally","realy" to "really","veryy" to "very")
   if(manualFix.containsKey(core))return@joinToString w.replace(Regex("(?i)"+Regex.escape(core)),manualFix[core]!!)
   if(core in ProtectedWords||core in TypoBase)return@joinToString w
  val fixed=TypoLib[core]
  if(fixed==null||core.length<3)w else w.replace(Regex("(?i)"+Regex.escape(core)),fixed)}}
fun normalizeCommand(text:String):String{
 var t=fixTypos(text)
 val syn=listOf("bring up" to "open","go to" to "open","come out of" to "exit from","come out" to "exit","close it" to "exit","go back home" to "go home","return to home" to "go home","take me home" to "go home")
 for((a,b) in syn)t=t.replace(Regex("(?i)\\b"+Regex.escape(a)+"\\b"),b)
 return t}

suspend fun tryCommands(ctx:Context,rawIn:String):String?{
 var raw=normalizeCommand(rawIn.trim())
 val lowAll=raw.lowercase()
 // GROK HUNT stage one
 val grokAsk=Regex("(?i)^(?:please )?(?:ask grok|grok hunt|hunt grok)(?: about| for)? (.+?)(?: and save(?: it)?)?[.!?]*$").find(raw.trim())
 if(grokAsk!=null){
  val topic=grokAsk.groupValues[1].trim()
  if(topic.isBlank())return "Ask Grok about what, Administrator?"
  if(!eyesOn(ctx))return "I need my eyes on in Accessibility first, Administrator. Without them I can open Grok but I cannot type, scroll, or save."
  val app=resolveApp(ctx,"grok")
  if(app==null||ctx.packageManager.getLaunchIntentForPackage(app.pkg)==null)
   return "I cannot find Grok on your phone, Administrator. Install it or rename it Grok in Apps, then ask again. I will not substitute another AI."
  GrokHunt.topic=topic;GrokHunt.capture="";GrokHunt.screens=0;GrokHunt.active=true
  val opened=openPkg(ctx,app.pkg,"Grok")
  if(opened.startsWith("I "))return opened
  delay(2600)
  val prompt="Answer clearly about: "+topic+". Separate confirmed facts from rumours, especially anything from posts. Give sources and dates where possible. Say plainly when you are unsure."
  ctx.sendBroadcast(Intent("com.administrator.zenni.CMD").setPackage(ctx.packageName)
   .putExtra("cmd","grok_start").putExtra("prompt",prompt).putExtra("topic",topic)
   .putExtra("save",!GrokHunt.incognito))
  return "Grok hunt started, Administrator: \""+topic+"\". I opened Grok and sent my strict prompt. Watch her answer. My bubble will float at the edge: tap Scroll+Save to move and capture, or Stop+Return when finished."+(if(GrokHunt.incognito)" Incognito: nothing is saved to storage or gallery." else "")}
 if(lowAll in listOf("what did grok say","grok report","show grok hunt","save grok hunt","grok saved")){
  val prefs=ctx.getSharedPreferences("zenni_grok",Context.MODE_PRIVATE)
  val topic=GrokHunt.topic.ifBlank{prefs.getString("topic","")?:""}
  val cap=GrokHunt.capture.ifBlank{if(GrokHunt.incognito)"" else prefs.getString("capture","")?:""}
  if(cap.isBlank())return "No Grok capture yet, Administrator. Start with: ask Grok about something and save it. Then use my bubble in Grok."
  val clean=cap.lines().map{it.trim()}.filter{it.length>2}.distinct().joinToString("\n")
  var savedNote=""
  if(!GrokHunt.incognito){
   saveKnowledge(ctx,"grok "+topic,"GROK HUNT - "+topic.uppercase()+"\nUnconfirmed until checked. Grok said:\n"+clean.take(6000))
   val fname="grok-"+topic.lowercase().replace(Regex("[^a-z0-9]+"),"-").trim('-').take(40)+"-"+System.currentTimeMillis()+".txt"
   if(sdWriteTest(ctx,fname,"Topic: "+topic+"\nDate: "+java.util.Date()+"\nScreens: "+GrokHunt.screens+"\n\n"+clean))
    savedNote="\nSaved to SD warehouse and my memory as unconfirmed, Administrator."
   else savedNote="\nSaved to my memory as unconfirmed, Administrator. SD warehouse was not reachable."}
  return "GROK HUNT - "+topic.uppercase()+"\nScreens captured: "+GrokHunt.screens+"\n\n"+clean.take(5000)+savedNote+"\n\nTreat this as what Grok said, not proven truth. Say \"check it\" and I will verify the claims."}
 if(lowAll=="cancel"||lowAll=="cancel that")return "Cancelled, Administrator. Nothing further will run from that instruction."
 val natural=listOf(
  Regex("(?i).*(need to calculate|something to calculate|get the calculator|bring up the calculator|do some mathematics|can't find my calculator|cannot find my calculator).*") to "open calculator",
  Regex("(?i).*(need to write|write something down|prepare a new note|new note).*") to "open notes",
  Regex("(?i).*(done browsing|finished with this|take me back to my home|somewhere i can start).*") to "home",
  Regex("(?i).*(can't find my browser|cannot find my browser|bring it up).*") to "open browser",
  Regex("(?i).*(check my battery|battery information).*") to "open battery settings",
  Regex("(?i).*(taking up space|available storage|check.*storage).*") to "open storage settings",
  Regex("(?i).*(listen to music).*youtube.*") to raw,
  Regex("(?i)^\\s*(chrome|youtube|whatsapp|calculator|settings)[.!]?\\s+open it[.!]?\\s*$") to "open "+lowAll.substringBefore(".").substringBefore(" ").trim())
 for((re,repl) in natural)if(re.matches(raw)){raw=repl;break}
 var parts=raw.split(Regex("(?i)\\s+(?:and\\s+)?then\\s+|\\s*;\\s*|,\\s*(?=(?:and\\s+)?(?:open|launch|search|return|go|switch|inspect|display|create|calculate|divide|multiply|screenshot|exit|delete|clear|leave|wait|navigate|close)\\b)|\\.\\s+(?=(?:open|launch|do not|don't|search|return|inspect|execute)\\b)|\\s+and\\s+(?=(?:open|launch|screenshot|search|return|go back|go home|exit|delete|clear|inspect|display|create a new tab|navigate|close|wait)\\b)|\\s*,?\\s*finally\\s+"))
  .map{it.trim().trim(',','.',' ')}.filter{it.isNotBlank()}
 if(parts.isEmpty())return null
 parts=parts.mapIndexed{i,p->if(i>0&&!Regex("(?i)^(open|launch|start|search|go|switch|return|calculate|divide|multiply|add|subtract|home|back|wait|inspect|display|create|close|delete|clear|screenshot|exit|navigate|do not|don.t|never|only|repeat)").containsMatchIn(p.trim())&&resolveApp(ctx,p.lowercase().trim())!=null)"open "+p else p}
 if(lowAll.contains("only the first instruction")&&parts.size>1)parts=listOf(parts[0])
 val cmdWords=Regex("(?i)\\b(open|launch|start|switch|return|go back|go home|home|exit|back|screenshot|search|calculate|divide|multiply|clear|delete|recents|data|inspect|report|display|settings|calculator|youtube|chrome|browser|gallery|clock|notes|repeat|previous|recent|cancel|wait|leave|navigate|close|new tab|alarms|which application|active application|current screen)\\b")
 if(!cmdWords.containsMatchIn(raw)&&parts.none{tryOpenAppProbe(it)})return null
 if(parts.size==1&&!cmdWords.containsMatchIn(raw)&&resolveApp(ctx,raw.lowercase())==null)return null
 val out=mutableListOf<String>()
 for((idx,p) in parts.withIndex()){
  val low=p.lowercase().trim()
  try{
  when{
   low.startsWith("do not")||low.startsWith("don't")||low.startsWith("never ")||low.contains("without changing")||low.contains("without modifying")||low.contains("without playing")||low.contains("without installing")||low.contains("without deleting")->
    out.add("Understood, Administrator. I will not touch that.")
   low.contains("only the first")||low.contains("ignore the remaining")||low.contains("await further")||low.contains("execute only")->
    out.add("Only what you said, Administrator. Nothing extra.")
   evalMath(p)!=null->out.add(evalMath(p)!!)
   settingsPage(ctx,low)!=null->out.add(LastSettingsMsg)
   low.contains("which application")||low.contains("active application")||low.contains("inspect the current screen")||low.contains("identify the active")->
    out.add(screenReport(ctx))
   low.contains("repeat the last")||low.contains("same application again")||low.contains("mentioned in my previous")||low.contains("most recently used")||low.contains("application i was using before")||low.contains("before this one")||low.contains("immediately before")||low.contains("two most recently")||low.contains("original application")||low.contains("active at the beginning")->
    {val hist=(ctx.getSharedPreferences("zenni_cmd",Context.MODE_PRIVATE).getString("history","")?:"").lines().filter{it.contains("|")}
     val wantPrev=low.contains("before")||low.contains("previous")||low.contains("two most")
     val pick=hist.getOrNull(if(wantPrev)1 else 0)
     if(pick==null)out.add("I have no earlier app in my memory yet, Administrator.")
     else out.add(openPkg(ctx,pick.substringBefore("|"),pick.substringAfter("|")))}
   low.contains("search for")||low.startsWith("search ")->
    {val q=p.substringAfter("search for",p.substringAfter("search ","")).trim().trim('.')
     val where=when{low.contains("youtube")||CmdState.lastPkg.contains("youtube")||lowAll.contains("youtube")&&idx>0->"youtube"
      low.contains("play store")||CmdState.lastPkg=="com.android.vending"->"play"
      else->"web"}
     try{when(where){
       "youtube"->ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://www.youtube.com/results?search_query="+Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
       "play"->ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("market://search?q="+Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
       else->ctx.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY,q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
      out.add("Searching for \""+q+"\", Administrator. I opened the results only, I pressed nothing inside.")}
     catch(e:Exception){try{ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com/search?q="+Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));out.add("Searching for \""+q+"\" in the browser, Administrator.")}catch(e2:Exception){out.add("The search refused to open, Administrator.")}}}
   low.contains("new tab")->
    {try{ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com")).setPackage("com.android.chrome").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));recordOpen(ctx,"com.android.chrome","Chrome");out.add("New tab ready in Chrome, Administrator. Old tabs untouched.")}catch(e:Exception){out.add(openPkg(ctx,"com.android.chrome","Chrome"))}}
   low.contains("most recently saved picture")||low.contains("newest")&&low.contains("picture")||low.contains("latest picture")||low.contains("recent pictures")->
    {var done=false
     try{val cur=ctx.contentResolver.query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,arrayOf(android.provider.MediaStore.Images.Media._ID),null,null,android.provider.MediaStore.Images.Media.DATE_ADDED+" DESC")
      if(cur!=null&&cur.moveToFirst()){val id=cur.getLong(0);val uri=android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,id)
       ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"image/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION));done=true}
      cur?.close()}catch(e:Exception){}
     out.add(if(done)"Showing your newest picture, Administrator. I changed nothing." else "I could not reach a recent picture, Administrator. Gallery permission may be off, or none exist.")}
   low.contains("alarm")->
    {try{ctx.startActivity(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));out.add("Showing your alarms, Administrator. I touched none of them.")}catch(e:Exception){out.add(tryOpenApp(ctx,"open clock")?:"Clock refused, Administrator.")}}
   low.contains("screenshot")||low.contains("capture screen")||low.contains("snap the screen")->
    {if(idx>0)delay(1400)
     if(!eyesOn(ctx))out.add("I cannot screenshot yet, Administrator. My eyes are off in Accessibility.")
     else{ctx.sendBroadcast(Intent("com.administrator.zenni.CMD").setPackage(ctx.packageName).putExtra("cmd","screenshot"));delay(700);out.add("Screenshot pressed, Administrator. It should be in your gallery.")}}
   low.contains("data")&&(low.contains("off")||low.contains("on"))&&low.length<30->
    {try{ctx.startActivity(Intent(if(Build.VERSION.SDK_INT>=29)"android.settings.panel.action.INTERNET_CONNECTIVITY" else android.provider.Settings.ACTION_DATA_ROAMING_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      out.add("Android will not let any app flip mobile data itself, Administrator. I opened the data panel: one tap finishes it.")}
     catch(e:Exception){out.add("Android blocks me from flipping data, Administrator, and the panel refused. Pull down the top bar and tap the data tile.")}}
   (low.contains("recents")&&(low.contains("clear")||low.contains("delete")||low.contains("remove")||low.contains("close all")))||low=="recents"->
    {if(!eyesOn(ctx))out.add("I need my eyes on in Accessibility to clear recents, Administrator.")
     else{ctx.sendBroadcast(Intent("com.administrator.zenni.CMD").setPackage(ctx.packageName).putExtra("cmd","clear_recents"));delay(1600);out.add("Recents cleared, Administrator, if your phone showed Clear all.")}}
   low=="home"||low=="go home"||low=="exit"||low.startsWith("exit ")||low.contains("return home")||low.contains("home screen")||low.contains("close the current application")->
    {if(eyesOn(ctx))ctx.sendBroadcast(Intent("com.administrator.zenni.CMD").setPackage(ctx.packageName).putExtra("cmd","home"))
     else try{ctx.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}catch(e:Exception){}
     out.add("Home, Administrator.")}
   low=="back"||low=="go back"||low.contains("return to the search")||low.contains("previous page")||low.contains("navigate backward")||low.contains("main settings page")->
    {if(eyesOn(ctx)){ctx.sendBroadcast(Intent("com.administrator.zenni.CMD").setPackage(ctx.packageName).putExtra("cmd","back"));delay(600);out.add("Back, Administrator.")}
     else out.add("I need my eyes on in Accessibility to press Back inside other apps, Administrator.")}
   low.startsWith("inspect")||low.startsWith("report")||low.contains("list the visible")||low.contains("available options")||low.contains("visible")->
    {delay(900);out.add(screenReport(ctx))}
   low.startsWith("wait")||low.contains("leave it")||low.contains("leave the")||low.contains("untouched")->
    out.add("Waiting, Administrator. Touching nothing.")
   low.contains("open a relevant result")||low.contains("open one relevant")||low.contains("open one result")->
    out.add("Hard truth, Administrator: I will not tap a search result blind. My eyes can read the results, tell me which one and I will open it. Nothing was pressed.")
   low.contains("wi-fi")||low.contains("wifi")->
    out.add(settingsPage(ctx,"wifi settings")?:"Wi-Fi settings refused, Administrator.")
   else->{val r=tryOpenApp(ctx,p)
     if(r!=null)out.add(r)
     else if(parts.size>1)out.add("I did not understand this part: \""+p+"\", Administrator. The rest still ran.")
     else return null}
  }}catch(e:Exception){out.add("That part failed, Administrator: \""+p+"\". I kept the completed parts and stopped pretending otherwise.")}
  if(idx<parts.size-1)delay(1700)
 }
 return out.joinToString("\n")}
fun tryOpenAppProbe(p:String):Boolean=Regex("(?i)^\\s*(please\\s+)?(open|launch|start|go to|switch to|return to|bring up|take me to)\\b").containsMatchIn(p)


fun tttWinner(b:List<String>):String{
 val lines=listOf(listOf(0,1,2),listOf(3,4,5),listOf(6,7,8),listOf(0,3,6),listOf(1,4,7),listOf(2,5,8),listOf(0,4,8),listOf(2,4,6))
 for(l in lines){val v=b[l[0]];if(v.isNotEmpty()&&v==b[l[1]]&&v==b[l[2]])return v}
 return if(b.all{it.isNotEmpty()})"draw" else ""}
fun tttBest(b:MutableList<String>,depth:Int,isMax:Boolean):Int{
 val w=tttWinner(b)
 if(w=="O")return 10-depth; if(w=="X")return depth-10; if(w=="draw")return 0
 var best=if(isMax)-100 else 100
 for(i in 0..8)if(b[i].isEmpty()){b[i]=if(isMax)"O" else "X";val sc=tttBest(b,depth+1,!isMax);b[i]=""
  best=if(isMax)maxOf(best,sc) else minOf(best,sc)}
 return best}
fun tttMove(board:List<String>,level:String):Int{
 val empty=(0..8).filter{board[it].isEmpty()}
 if(empty.isEmpty())return -1
 if(level=="Easy"&&kotlin.random.Random.nextFloat()<0.55f)return empty.random()
 if(level=="Normal"&&kotlin.random.Random.nextFloat()<0.22f)return empty.random()
 var best=-100;var pick=empty[0]
 for(i in empty){val b=board.toMutableList();b[i]="O";val sc=tttBest(b,0,false)
  if(sc>best){best=sc;pick=i}}
 return pick}
class MainActivity:ComponentActivity(){
 override fun onResume(){super.onResume();ZenniState.foreground=true;ZenniState.resumedAt=System.currentTimeMillis()}
 override fun onPause(){ZenniState.foreground=false;ZenniState.pausedAt=System.currentTimeMillis();getSharedPreferences("zenni",Context.MODE_PRIVATE).edit().putLong("lastExit",ZenniState.pausedAt).apply();super.onPause()}
 override fun onCreate(b:Bundle?){super.onCreate(b)
  if(Build.VERSION.SDK_INT>=33)try{requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"),7)}catch(e:Exception){}
  try{scheduleGreetings(this)}catch(e:Exception){}
  // draw something first so splash never hangs, then load app
  val tv=android.widget.TextView(this);tv.text="Zenni is waking, Administrator…"
  tv.setTextColor(android.graphics.Color.WHITE);tv.textSize=18f
  tv.gravity=android.view.Gravity.CENTER
  tv.setBackgroundColor(android.graphics.Color.rgb(24,12,48))
  setContentView(tv)
  tv.postDelayed({try{setContent{App()}}catch(e:Exception){tv.text="Zenni hit a wall: "+e.message}},350)}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun App(){
 val ctxInit=LocalContext.current
 val saved=remember{loadState(ctxInit)}
 var dark by remember{mutableStateOf(saved?.dark?:true)}; var incognito by remember{mutableStateOf(false)}; var incogStart by remember{mutableStateOf(-1)}
 GrokHunt.incognito=incognito
  val bg=if(incognito)Color(0xFF000000) else if(dark)Bg else LightBg; val panel=if(incognito)Color(0xFF0D0D0D) else if(dark)Panel else LightPanel
 val fg=if(incognito)Color(0xFFF2F2F2) else if(dark)Cream else Color(0xFF221243)
 val muted=if(incognito)Color(0xFF9A9A9A) else if(dark)Muted else Color(0xFF5B4A8A)
 val accent=if(incognito)Color(0xFFD9D9D9) else if(dark)Gold else Color(0xFF6D28D9)
 var lineSeed by remember{mutableStateOf(saved?.lineSeed?:((System.currentTimeMillis()%Lines.size).toInt()))}
 val chats=remember{mutableStateListOf<Chat>().apply{if(saved!=null)addAll(saved.chats) else add(Chat(1,"New chat",lineSeed))}}
 var currentId by remember{mutableStateOf(saved?.currentId?:1)}; var nextId by remember{mutableStateOf(saved?.nextId?:2)}
 val autoNewDone=remember{mutableStateOf(false)}
 if(!autoNewDone.value){autoNewDone.value=true
  val lastExit=ctxInit.getSharedPreferences("zenni",Context.MODE_PRIVATE).getLong("lastExit",0L)
  val cur=chats.firstOrNull{it.id==currentId}
  if(lastExit>0L&&System.currentTimeMillis()-lastExit>=120000L&&cur!=null&&cur.msgs.isNotEmpty()){
   val empty=chats.firstOrNull{it.msgs.isEmpty()&&!it.archived}
   if(empty!=null)currentId=empty.id else{lineSeed=(lineSeed+1)%Lines.size;val c=Chat(nextId++,"New chat",lineSeed);chats.add(0,c);currentId=c.id}}}
 var input by remember{mutableStateOf("")}; var pasted by remember{mutableStateOf("")}
 var attachedUri by remember{mutableStateOf<String?>(null)}; var attachedMap by remember{mutableStateOf("")}; var lastImageMap by remember{mutableStateOf("")}; var readingImage by remember{mutableStateOf(false)}; var attachedPdfText by remember{mutableStateOf("")}; var attachedPdfName by remember{mutableStateOf("")}; val chatPdf=remember{mutableStateMapOf<Int,String>()}; val chatPdfName=remember{mutableStateMapOf<Int,String>()}
 var showAttach by remember{mutableStateOf(false)}; var bubbleMenu by remember{mutableStateOf<Int?>(null)}; var speakingIdx by remember{mutableStateOf<Int?>(null)}; var editingIndex by remember{mutableStateOf<Int?>(null)}
 var search by remember{mutableStateOf("")}; var showArch by remember{mutableStateOf(false)}
 var showSettings by remember{mutableStateOf(false)}; var showGames by remember{mutableStateOf(false)}; var gameTab by remember{mutableStateOf("list")};
 var guidePrefs=ctxInit.getSharedPreferences("zenni_guide",Context.MODE_PRIVATE)
 var guideTask by remember{mutableStateOf(guidePrefs.getString("task","")?:"")}
 var guideSteps by remember{mutableStateOf<List<String>>((guidePrefs.getString("steps","")?:"").split("\n---\n").filter{it.isNotBlank()})}
 var guideIdx by remember{mutableStateOf<Int>(guidePrefs.getInt("idx",0))}
 var showGuide by remember{mutableStateOf(false)}
 var guideStuck by remember{mutableStateOf(false)}
 var guideConfirmLink by remember{mutableStateOf("")}; var showNotifs by remember{mutableStateOf(false)}; var showApps by remember{mutableStateOf(false)}; var appSearch by remember{mutableStateOf("")}; var renamePkg by remember{mutableStateOf<String?>(null)}; var aliasInput by remember{mutableStateOf("")}; var aliasTick by remember{mutableStateOf(0)}; val notifSel=remember{mutableStateListOf<String>()}; var notifTick by remember{mutableStateOf(0)}; var showForget by remember{mutableStateOf(false)}; var voiceOn by remember{mutableStateOf(ctxInit.getSharedPreferences("zenni_keys",Context.MODE_PRIVATE).getBoolean("voiceOn",false))}; var pending by remember{mutableStateOf(0)}; val pendingChats=remember{mutableStateListOf<Int>()}; val replyGen=remember{mutableStateMapOf<Int,Int>()}; val keyPrefs=remember{ctxInit.getSharedPreferences("zenni_keys",Context.MODE_PRIVATE)}; LaunchedEffect(Unit){ZenniVoice.init(ctxInit)}
 var groqKey by remember{mutableStateOf(keyPrefs.getString("groq","")?.ifBlank{saved?.groqKey?:""}?:(saved?.groqKey?:""))}; var openRouterKey by remember{mutableStateOf(keyPrefs.getString("openrouter","")?.ifBlank{saved?.openRouterKey?:""}?:(saved?.openRouterKey?:""))}; var cloudflareToken by remember{mutableStateOf(keyPrefs.getString("cloudflare","")?.ifBlank{saved?.cloudflareToken?:""}?:(saved?.cloudflareToken?:""))}; var cloudflareAccount by remember{mutableStateOf(saved?.cloudflareAccount?.ifBlank{"48d3dbd9171bc63ab98f109b307c8dc0"}?:"48d3dbd9171bc63ab98f109b307c8dc0")}
 var geminiKey by remember{mutableStateOf(keyPrefs.getString("gemini","")?:"")}
  var tavilyKey by remember{mutableStateOf(keyPrefs.getString("tavily","")?:"")}
 var test1 by remember{mutableStateOf(0)}; var test2 by remember{mutableStateOf(0)}; var test3 by remember{mutableStateOf(0)}; var test4 by remember{mutableStateOf(0)}; var testMsg1 by remember{mutableStateOf("")}; var testMsg2 by remember{mutableStateOf("")}; var testMsg3 by remember{mutableStateOf("")}; var testMsg4 by remember{mutableStateOf("")}; var test5 by remember{mutableStateOf(0)}; var testMsg5 by remember{mutableStateOf("")}
  var textSize by remember{mutableStateOf(saved?.textSize?:16f)}
 val ctx0=LocalContext.current
 LaunchedEffect(groqKey,openRouterKey,cloudflareToken,cloudflareAccount,geminiKey,tavilyKey){if(groqKey.isNotBlank()||openRouterKey.isNotBlank()||cloudflareToken.isNotBlank()||geminiKey.isNotBlank()||tavilyKey.isNotBlank())keyPrefs.edit().putString("groq",groqKey).putString("openrouter",openRouterKey).putString("cloudflare",cloudflareToken).putString("account",cloudflareAccount).putString("gemini",geminiKey).putString("tavily",tavilyKey).apply()}
  val reminders=remember{mutableStateListOf<Reminder>().apply{addAll(loadReminders(ctx0))}}
 var nowMs by remember{mutableStateOf(System.currentTimeMillis())}
 var greetedHour by remember{mutableStateOf(-1)}
 val counts=remember{mutableStateMapOf<String,Int>()}
 val drawer=rememberDrawerState(DrawerValue.Closed); val scope=rememberCoroutineScope()
 val listState=rememberLazyListState(); val ctx=LocalContext.current
 val imagePicker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->
  if(uri!=null){attachedUri=uri.toString();attachedMap="";attachedPdfText="";attachedPdfName="";readingImage=true
   scope.launch{val type=ctx.contentResolver.getType(uri)?:""
    if(type.contains("pdf")){val txt=readPdfText(ctx,uri);attachedPdfText=txt
     var nm="PDF";try{ctx.contentResolver.query(uri,null,null,null,null)?.use{c->if(c.moveToFirst()){val i=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);if(i>=0)nm=c.getString(i)?:"PDF"}}}catch(e:Exception){}
     attachedPdfName=nm;readingImage=false
     Toast.makeText(ctx,if(txt.isBlank())"I could not read that PDF" else "PDF read on your phone. Ask me about it.",Toast.LENGTH_LONG).show()}
    else{val map=ocrImageMap(ctx,uri);attachedMap=map;readingImage=false
     Toast.makeText(ctx,if(map=="NO_TEXT_FOUND")"I found no text in that image" else if(map.isBlank())"I could not read that image" else "Image read on your phone. Ask me about it.",Toast.LENGTH_LONG).show()}}}}
 val sdPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri->
  if(uri!=null){try{ctx.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)}catch(e:Exception){}
   ctx.getSharedPreferences("zenni_sd",Context.MODE_PRIVATE).edit().putString("tree",uri.toString()).apply()
   val ok=sdMakeFolders(ctx,uri)
   Toast.makeText(ctx,if(ok)"SD warehouse ready, Administrator. Folders made: library, knowledge, tests, code, cache." else "Folder granted, but I could not make my folders inside it.",Toast.LENGTH_LONG).show()}}
 val chat=chats.firstOrNull{it.id==currentId}?:chats.first()
 var listening by remember{mutableStateOf(false)}
 val recognizer=remember{try{if(SpeechRecognizer.isRecognitionAvailable(ctx))zenniRecognizer(ctx) else null}catch(e:Exception){null}}
 DisposableEffect(Unit){onDispose{try{recognizer?.destroy()}catch(e:Exception){}}}
 val sendRef=remember{mutableStateOf<((String)->Unit)?>(null)}
 fun toggleMic(){
  if(listening){try{recognizer?.stopListening()}catch(e:Exception){};listening=false;return}
  if(ctx.checkSelfPermission("android.permission.RECORD_AUDIO")!=PackageManager.PERMISSION_GRANTED){
   try{(ctx as? ComponentActivity)?.requestPermissions(arrayOf("android.permission.RECORD_AUDIO"),11)}catch(e:Exception){}
   Toast.makeText(ctx,"Allow microphone, then tap mic again",Toast.LENGTH_LONG).show();return}
  if(recognizer==null){Toast.makeText(ctx,"No speech service on this phone",Toast.LENGTH_LONG).show();return}
  ZenniVoice.stop()
  recognizer.setRecognitionListener(object:RecognitionListener{
   override fun onReadyForSpeech(p:Bundle?){listening=true}
   override fun onBeginningOfSpeech(){}
   override fun onRmsChanged(v:Float){}
   override fun onBufferReceived(b:ByteArray?){}
   override fun onEndOfSpeech(){listening=false}
   override fun onError(e:Int){listening=false;if(e!=7&&e!=6)Toast.makeText(ctx,"I did not catch that. Tap mic and try again",Toast.LENGTH_SHORT).show()}
   override fun onResults(r:Bundle?){listening=false;val t=r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty();if(t.isNotEmpty()){input="";sendRef.value?.invoke(t)}}
   override fun onPartialResults(r:Bundle?){val t=r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
   }
   override fun onEvent(t:Int,p:Bundle?){}
  })
  val intent=Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{
   putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
   putExtra(RecognizerIntent.EXTRA_LANGUAGE,"en-US");putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true)
   putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1)}
  try{listening=true;recognizer.startListening(intent)}catch(e:Exception){listening=false;Toast.makeText(ctx,"Mic could not start",Toast.LENGTH_SHORT).show()}
 }
 LaunchedEffect(Unit){withContext(Dispatchers.IO){cleanupTempPics(ctxInit)}}
  LaunchedEffect(Unit){while(true){try{if(android.provider.Settings.canDrawOverlays(ctxInit))ctxInit.startService(Intent(ctxInit,ZenniOrbService::class.java))}catch(e:Exception){};delay(4000)}}
 LaunchedEffect(Unit){snapshotFlow{
   val sb=StringBuilder();sb.append(dark).append('|').append(textSize).append('|').append(groqKey).append(openRouterKey).append(cloudflareToken).append(cloudflareAccount).append('|').append(currentId).append('|').append(nextId).append('|').append(lineSeed)
   for(c in chats){sb.append('#').append(c.id).append('|').append(c.title).append('|').append(c.pinned).append('|').append(c.archived).append('|').append(c.msgs.size)
    for(m in c.msgs)sb.append('~').append(m.user).append(m.text.length).append(m.text.hashCode())}
   sb.toString()}.collect{if(!incognito)saveState(ctx,chats,currentId,nextId,dark,textSize,groqKey,openRouterKey,cloudflareToken,cloudflareAccount,lineSeed)}}
 LaunchedEffect(Unit){while(true){
  nowMs=System.currentTimeMillis()
   if(ZenniState.pausedAt>0L&&ZenniState.resumedAt>ZenniState.pausedAt&&ZenniState.resumedAt-ZenniState.pausedAt>=120000L){
    ZenniState.pausedAt=0L;val cur=chats.firstOrNull{it.id==currentId}
    if(cur!=null&&cur.msgs.isNotEmpty()){val empty=chats.firstOrNull{it.msgs.isEmpty()&&!it.archived};if(empty!=null)currentId=empty.id else{lineSeed=(lineSeed+1)%Lines.size;val c=Chat(nextId++,"New chat",lineSeed);chats.add(0,c);currentId=c.id}}}
   if(reminders.removeAll{it.at<=nowMs})saveReminders(ctx,reminders)
  delay(1000)}}
 LaunchedEffect(chat.msgs.size,pending){
  if(chat.msgs.isNotEmpty()){delay(80);listState.scrollToItem(chat.msgs.lastIndex,100000)}}
 LaunchedEffect(currentId){if(editingIndex!=null)input="";editingIndex=null;bubbleMenu=null}
 fun newChat(close:Boolean=true){val empty=chats.firstOrNull{it.msgs.isEmpty()&&!it.archived};if(empty!=null){currentId=empty.id}else{lineSeed=(lineSeed+1)%Lines.size;val c=Chat(nextId++,"New chat",lineSeed);chats.add(0,c);currentId=c.id};if(close)scope.launch{drawer.close()}}
 fun deleteChat(c:Chat){val wasCurrent=currentId==c.id;chats.remove(c);editingIndex=null;bubbleMenu=null
  if(chats.none{!it.archived})newChat(false)
  else if(wasCurrent)currentId=chats.first{!it.archived}.id}
 fun send(spoken:String?=null){
  val followWords=(spoken?:input).lowercase()
  val imgMap=if(attachedMap.isNotBlank())attachedMap else if(lastImageMap.isNotBlank()&&(followWords.contains("answer")||followWords.contains("question")||followWords.contains("that")||followWords.any{it.isDigit()}))lastImageMap else ""
  if(attachedMap.isNotBlank()&&attachedMap!="NO_TEXT_FOUND")lastImageMap=attachedMap
  val typedRaw=(spoken?:input).trim()
  if(readingImage){Toast.makeText(ctx,"Wait, Administrator. I am still reading that image.",Toast.LENGTH_SHORT).show();return}
   val sentUri=attachedUri?:"";val sentPdfText=attachedPdfText;val sentPdfName=attachedPdfName
  if(sentPdfText.isNotBlank()){chatPdf[chat.id]=sentPdfText;chatPdfName[chat.id]=sentPdfName}
  val typed=if(typedRaw.isEmpty()&&sentPdfText.isNotBlank())"I posted a PDF" else if(typedRaw.isEmpty()&&imgMap.isNotBlank()&&imgMap!="NO_TEXT_FOUND")"Look at this image and tell me what it says" else typedRaw
  val t=listOf(pasted.trim(),typed).filter{it.isNotEmpty()}.joinToString("\n\n")
  if(t.isEmpty())return; val sentPasted=pasted; input=""; pasted=""; attachedUri=null; attachedMap=""; attachedPdfText=""; attachedPdfName=""
  editingIndex?.let{idx->replyGen[chat.id]=(replyGen[chat.id]?:0)+1;while(chat.msgs.size>idx)chat.msgs.removeAt(chat.msgs.lastIndex);editingIndex=null}
  if(chat.msgs.isEmpty()&&chat.title=="New chat") chat.title=(if(typed.isNotEmpty())typed else "Pasted text").take(34)
  if(sentPasted.isNotBlank())chat.msgs.add(Msg(sentPasted.trim(),true,sentPasted.trim().split(Regex("\\s+")).size))
  if(typed.isNotEmpty())chat.msgs.add(Msg(typed,true,imageUri=if(sentPdfText.isBlank())sentUri else ""))
  val key=t.lowercase().trim(); val n=counts[key]?:0; counts[key]=n+1
   val gamePick=when{
    listOf("memory match","memory game").any{key.contains(it)}->"memory"
    key.contains("gomoku")||key.contains("five in a row")->"gomoku"
    listOf("rock paper","rps").any{key.contains(it)}->"rps"
    listOf("tic tac toe","tic-tac-toe","tictactoe").any{key.contains(it)}->"ttt"
    else->null}
   if(gamePick!=null||key.trim('.','!','?') in listOf("game","games","list of games","play game","play a game","i want to play a game","i want to play game","show games","games list")||listOf("play a game","list of games","want to play").any{key.contains(it)}){
    gameTab=gamePick?:"list"
    chat.msgs.add(Msg(if(gamePick==null)"Games, Administrator: tic-tac-toe, memory match, Gomoku, rock paper scissors. Opening the list, pick one." else "Opening it, Administrator. Watch my cursor when I move.",false))
    showGames=true;return}
  val remAt=Regex("remind me(?: to| of| about)? (.+?) (?:at|on) (\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?",RegexOption.IGNORE_CASE).find(typed)
   ?:Regex("remind me (?:at|on) (\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?(?:\\s+to\\s+(.+))?",RegexOption.IGNORE_CASE).find(typed)?.let{
     Regex("remind me(?: to| of| about)? (.+?) (?:at|on) (\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?",RegexOption.IGNORE_CASE).find("remind me to "+it.groupValues[4].ifEmpty{"your reminder"}+" at "+it.groupValues[1]+":"+it.groupValues[2].ifEmpty{"00"}+" "+it.groupValues[3])}
  val remIn=Regex("remind me(?: to| of| about)? (.+?) in (\\d+)\\s*(second|seconds|sec|minute|minutes|min|hour|hours|day|days)",RegexOption.IGNORE_CASE).find(typed)
   ?:Regex("remind me in (\\d+)\\s*(second|seconds|sec|minute|minutes|min|hour|hours|day|days)(?:\\s+to\\s+(.+))?",RegexOption.IGNORE_CASE).find(typed)?.let{
     Regex("remind me(?: to| of| about)? (.+?) in (\\d+)\\s*(second|seconds|sec|minute|minutes|min|hour|hours|day|days)",RegexOption.IGNORE_CASE).find("remind me to "+it.groupValues[3].ifEmpty{"your reminder"}+" in "+it.groupValues[1]+" "+it.groupValues[2])}
  var confirm:String?=null
  if(remAt!=null){val hhRaw=remAt.groupValues[2].toInt();val mmRaw=remAt.groupValues[3].toIntOrNull()?:0;val ap=remAt.groupValues[4].lowercase()
   if(hhRaw>23||mmRaw>59||(ap.isNotEmpty()&&hhRaw !in 1..12))confirm="That time does not exist, Administrator. Give me a real one, like 4pm or 16:30, and I will set it."
   var hh=hhRaw.coerceAtMost(23);val mm=mmRaw.coerceAtMost(59)
   if(ap=="pm"&&hh<12)hh+=12; if(ap=="am"&&hh==12)hh=0
   val cal=Calendar.getInstance().apply{set(Calendar.HOUR_OF_DAY,if(ap.isEmpty()&&hh in 1..12)hh%12 else hh);set(Calendar.MINUTE,mm);set(Calendar.SECOND,0)}
   if(ap.isEmpty()&&hh in 1..12){while(cal.timeInMillis<=System.currentTimeMillis())cal.add(Calendar.HOUR_OF_DAY,12)}
   else if(cal.timeInMillis<=System.currentTimeMillis())cal.add(Calendar.DAY_OF_YEAR,1)
   val low=typed.lowercase()
   if(low.contains("tomorrow")){val t=Calendar.getInstance().apply{add(Calendar.DAY_OF_YEAR,1)};cal.set(t.get(Calendar.YEAR),t.get(Calendar.MONTH),t.get(Calendar.DATE),cal.get(Calendar.HOUR_OF_DAY),cal.get(Calendar.MINUTE))}
   val wd=listOf("sunday","monday","tuesday","wednesday","thursday","friday","saturday").indexOfFirst{Regex("\\bon\\s+"+it+"\\b|\\b"+it+"\\s+(at|by)\\b").containsMatchIn(low)}
   if(wd>=0){var guard=0;while(cal.get(Calendar.DAY_OF_WEEK)!=wd+1&&guard<8){cal.add(Calendar.DAY_OF_YEAR,1);guard++}}
   if(confirm==null){reminders.add(Reminder(remAt.groupValues[1].trim(),cal.timeInMillis));scheduleZenniAlarm(ctx,cal.timeInMillis,"Zenni reminder",remAt.groupValues[1].trim(),((cal.timeInMillis/1000)%2000000000).toInt());saveReminders(ctx,reminders)
   confirm="Done. I will remind you to ${remAt.groupValues[1].trim()} at ${clockLabelSec(cal.timeInMillis)}. It will come as a notification, not in this chat."}}
  else if(remIn!=null){val amtRaw=remIn.groupValues[2].toLongOrNull();val amt=amtRaw?.coerceIn(1L,10000L)?:10000L;val mult=when{remIn.groupValues[3].startsWith("day")->86400000L;remIn.groupValues[3].startsWith("hour")->3600000L;remIn.groupValues[3].startsWith("sec")->1000L;else->60000L}
   val at=System.currentTimeMillis()+amt*mult;reminders.add(Reminder(remIn.groupValues[1].trim(),at));scheduleZenniAlarm(ctx,at,"Zenni reminder",remIn.groupValues[1].trim(),((at/1000)%2000000000).toInt());saveReminders(ctx,reminders)
   confirm="Done. I will remind you to ${remIn.groupValues[1].trim()} at ${clockLabelSec(at)}."+(if(amtRaw==null||amtRaw>10000L)" That number was too large, so I capped it at 10000." else "")+" It will come as a notification, not in this chat."}
  pending++;pendingChats.add(chat.id)
  val gen=replyGen[chat.id]?:0;val genChat=chat.id;scope.launch{delay(40);if(chat.msgs.isNotEmpty())listState.scrollToItem(chat.msgs.lastIndex,100000);delay(550)
    val profile=ctx.getSharedPreferences("zenni_profile",Context.MODE_PRIVATE)
    val nameMatch=Regex("(?i)my real name is ([a-z ]+?)( but| and|\\.|$)").find(t)
    if(nameMatch!=null&&!incognito)profile.edit().putString("realName",nameMatch.groupValues[1].trim().split(" ").joinToString(" "){it.replaceFirstChar{c->c.uppercase()}}).apply()
    val repeatAsk=t.lowercase().trim().trim('.','!','?') in listOf("again","say that again","say it again","repeat that","repeat","speak that","read that","say that","say what you just said again","say what you just say again","say what you said again","what did you just say","what did you say")
    val prevAnswer=chat.msgs.lastOrNull{!it.user}?.text
     val prevUserAsk=chat.msgs.filter{it.user}.dropLast(1).lastOrNull()?.text?.lowercase()?.trim()
     val sameAskRepeat=prevAnswer!=null&&prevUserAsk!=null&&prevUserAsk==t.lowercase().trim()&&imgMap.isBlank()
    val profileAnswer=when{
     (repeatAsk||sameAskRepeat)&&prevAnswer!=null->prevAnswer
     t.lowercase().contains("my real name")&&!t.lowercase().contains("is ")&&profile.getString("realName","")!!.isNotBlank()->"Your real name is "+profile.getString("realName","")+". I will not call you that on a normal day, Administrator."
     nameMatch!=null->"Saved, Administrator. I will remember it, and I will not call you that on a normal day."
     else->null}
    val local=tryCommands(ctx,typed.ifEmpty{t})?:profileAnswer?:reply(typed.ifEmpty{t},n,if(sentPasted.isNotBlank())sentPasted.trim().split(Regex("\\s+")).size else 0)
    val lowSelf=t.lowercase().trim().trim('.','!','?')
    val selfAsk=listOf("who are you","who am i","what are you","your name","how old are you","your age","your birthday","when were you born","what can you do","are you a cat","do you sleep","hello","hi","hey","bye","brb","i'm back","im back","thank you","thanks","good morning","good afternoon","good evening","good night","how are you").any{lowSelf==it||lowSelf.startsWith(it+" ")}
    val localStrong=selfAsk||profileAnswer!=null||(!local.startsWith("That needs my Deep")&&!local.contains("Dictionary brain connects")&&t.trim().split(Regex("\\s+")).size<=6&&listOf("who is","what is","when","where","latest","price","news").none{lowSelf.contains(it)})
    val read=breakdownIntent(typed.ifEmpty{t})
    val deepSearch=t.lowercase().contains("deep search")||t.lowercase().startsWith("deep:")
     val conceptAsk=Regex("^(define|explain|discuss|describe|list|outline|compare|differentiate)\\b").containsMatchIn(t.lowercase().trim())&&t.trim().split(Regex("\\s+")).size>=3
     val pdfAsk=t.lowercase().contains("pdf")&&listOf("make","create","turn","pdf this","pdf that","as pdf","into pdf","to pdf").any{t.lowercase().contains(it)}
     val needsDeep=!localStrong&&(pdfAsk||(conceptAsk||read.chosen!="dictionary")&&(deepSearch||conceptAsk||local.startsWith("That needs my Deep")||local.contains("Dictionary brain connects")))
    val steps=mutableListOf<String>()
    steps.add("Reading your message|You said: \""+t.take(80)+"\". I worked out what kind of ask this is before doing anything.")
    steps.add("Breaking it down|"+read.parts+" I "+read.why+", so I followed that meaning before looking for anything.")
    val lowT=t.lowercase()
    val pdfText=chatPdf[genChat]?:"";val pdfName=chatPdfName[genChat]?:"your PDF"
    val pdfInChat=pdfText.isNotBlank()&&(sentPdfText.isNotBlank()||lowT.contains("pdf")||lowT.contains("section")||lowT.contains("what is it about")||lowT.contains("bring out")||lowT.contains("summar")||lowT.contains("explain it")||Regex("\\b\\d+\\s*\\(?[a-z]\\)\\b").containsMatchIn(lowT))
    val pdfSave=pdfInChat&&(lowT.contains("save this")||lowT.contains("remember this")||lowT.contains("save it")||lowT.contains("remember it"))
    val pdfBring=pdfInChat&&!pdfSave&&listOf("bring out","give me","show me","what is under","list the headlines","list all","how many pages","what page").any{lowT.contains(it)}
    val pdfAskQ=pdfInChat&&!pdfSave&&!pdfBring&&(sentPdfText.isNotBlank()||listOf("explain","summar","answer","what does","mean","question","about").any{lowT.contains(it)})
    val pdfPicked=if(pdfInChat)pickPdfSection(pdfText,t) else "" to ""
    val isCreate=!pdfAskQ&&(pdfAsk||listOf("code","write","make a","create","story","poem","translate","summarize","summarise","fix this","game").any{lowT.contains(it)})
    val isFact=!localStrong&&(pdfAskQ||deepSearch||listOf("who","when","where","latest","lastest","newest","news","price","today","born","search","look up","version","released","release","current","how much","how many","how to","recipe","cook","what is","whats","what's").any{lowT.contains(it)}||!t.contains(" "))
    val lastSubject=chat.msgs.filter{it.user}.map{it.text.lowercase().trim()}.lastOrNull{it.startsWith("who is ")||it.startsWith("what is ")}?.removePrefix("who is ")?.removePrefix("what is ")?.trim()?:""
    val prevHeadline=chat.msgs.filter{!it.user}.lastOrNull()?.text?.lines()?.firstOrNull()?.trim()?:""
    val contextSubject=lastSubject.ifBlank{
     if(prevHeadline.isNotBlank()&&prevHeadline==prevHeadline.uppercase()&&prevHeadline.length in 2..40)prevHeadline.lowercase()
     else chat.msgs.filter{it.user}.dropLast(1).lastOrNull()?.text?.let{cleanSearchQuery(it)}?:""}
    val picIntent=detectPicIntent(t,contextSubject)
    val picOnly=picIntent.kind in listOf("clear","context")&&!lowT.contains("who is")&&!lowT.contains("recipe")&&!lowT.contains("how to")
    if(picIntent.kind!="none")steps.add("Picture intent|Classification: "+picIntent.kind+". "+when(picIntent.kind){
     "clear"->"You want to see existing pictures of \""+picIntent.subject+"\", so I searched immediately."
     "context"->"Your request leaned on our conversation, so \"some\" means \""+picIntent.subject+"\" from before. No need to repeat yourself."
     else->"You want pictures, but of what is not clear and our conversation does not say. I will ask instead of guessing."})
    val contextQ=if(lastSubject.isNotBlank()&&(lowT in listOf("birth","born","age","debut")||lowT.contains("she ")||lowT.contains("her ")||lowT.contains("he ")||lowT.contains("his ")))lastSubject+" "+t else t
    val recalled=if(!incognito&&confirm==null&&!pdfInChat&&!pdfAsk&&!isCreate&&!localStrong&&!lowT.contains("check again"))recallKnowledge(ctx,contextQ) else null
    if(recalled!=null)steps.add("Found it in my memory|I already learned this from a past search, so I arranged the part you asked for. No key used, no data used.")
    else if(!localStrong&&!isCreate)steps.add("Checking my memory|Nothing saved matches this yet, so this one needs outside help.")
     if(localStrong)steps.add("Answering myself|This is about me, you, or normal talk. No internet, no key, no data used.")
    if(isCreate&&needsDeep)steps.add("This needs the Deep brain|Creating or coding is not a web search job. Searching would only dump articles, so I skipped the web and went straight to the keys.")
    val own=if(confirm==null&&recalled==null&&(isFact||picIntent.kind in listOf("clear","context"))&&!isCreate)ownSearch(if(picOnly)picIntent.subject else t) else SearchReport("",emptyList(),"",emptyList())
     steps.addAll(own.steps)
     val web0=if(incognito)"" else if(confirm==null&&recalled==null&&isFact&&!isCreate)webSearch(t,tavilyKey) else ""
    val web=if(web0.isBlank()&&!incognito&&recalled==null&&isFact&&!isCreate){val subj=t.lowercase().replace(Regex("\\b(birthday|born|birth|age|who is|when is|which year)\\b"),"").trim();if(subj.isNotBlank()&&subj!=t.lowercase())webSearch(subj,tavilyKey) else web0} else web0
     val mode=answerMode(t)
     steps.add("Choosing how to answer|Mode: "+mode.first+". Route: "+when{read.chosen=="dictionary"->"dictionary first";listOf("latest","news","price","version","today").any{lowT.contains(it)}->"fresh sources, this can expire";listOf("download","install","app").any{lowT.contains(it)}->"official place / Play Store";listOf("watch","video").any{lowT.contains(it)}->"video, because you want to watch";listOf("error","code","github").any{lowT.contains(it)}->"docs and code places";conceptAsk->"saved parts first, then key";else->"memory, then web"}+". Not every search goes to the same place.")
     if(!incognito&&isFact&&!isCreate&&recalled==null){
      if(web.isNotBlank())steps.add("PLACE:Tavily|My own search ran first. Then Tavily added fresh sources to strengthen it. I compare both and rewrite everything myself.")
      else steps.add("PLACE:Tavily|My own search ran first. Tavily added nothing this time, so I work from my own results alone.")}
    BrainLog.steps=mutableListOf()
    val definePhrase=t.lowercase().replace(Regex("^define (the term |the |term )?"),"").trim()
     val dictAnswer=if(!incognito&&read.chosen=="dictionary"&&read.target.length>2&&read.target!="the"&&(!t.lowercase().startsWith("define")||definePhrase.split(Regex("\\s+")).size<=1))dictionaryLookup(ctx,read.target) else null
    if(dictAnswer!=null)steps.add("Dictionary|Looked up \""+read.target+"\" in my dictionary and saved it, so next time is offline.")
    val screenAsk=listOf("look at my screen","what is this","what am i looking at","see my screen","read my screen").any{lowT.contains(it)}
    val screenMap=if(screenAsk)ctx.getSharedPreferences("zenni_eyes",Context.MODE_PRIVATE).getString("screen_map","")?:"" else ""
    if(screenAsk)steps.add("Zenni eyes|"+if(screenMap.isBlank())"I have no screen map yet. My eyes may be off in Accessibility, or the app is blocking me." else "Read your screen structure on the phone: text, buttons and positions. No picture was taken or sent.")
    if(imgMap.isNotBlank()&&imgMap!="NO_TEXT_FOUND")steps.add("Reading your image|Read the text and positions on your phone. The image itself was not sent and will not be saved; only this map and your words go to the key.")
    val brain=if(!incognito&&!pdfBring&&!pdfSave&&(needsDeep||(isFact&&!isCreate)||pdfAskQ||(screenAsk&&screenMap.isNotBlank())||(imgMap.isNotBlank()&&imgMap!="NO_TEXT_FOUND"))&&confirm==null&&recalled==null)deepBrain(groqKey,openRouterKey,cloudflareToken,cloudflareAccount,geminiKey,chat.msgs.toList(),if(imgMap.isNotBlank()&&imgMap!="NO_TEXT_FOUND")t+"\n\nImage map read on Administrator phone (text and positions only, image not sent):\n"+imgMap+"\nThe map contains the questions or content. Answer them fully using your own knowledge. If Administrator did not specify which, answer ALL." else if(pdfAskQ)"PDF QUESTION. Administrator asked: "+t+"\n\nPicked part from the PDF named "+pdfName+" (only this part, picked by Zenni systems on the phone):\n"+pdfPicked.second+"\n\nAnswer Administrator question from this part first. Use web evidence if given to check accuracy. Own words, clear, headlines in full caps if needed. Never mention picking, keys or comparing." else if(pdfAsk)"PDF DOCUMENT TASK. Administrator request: "+t+"\n\nMaterial to arrange into the PDF (if the request says that/this/above, this is it; if it names a topic, write the document on that topic; if notes are pasted in the request, arrange those notes and add nothing invented):\n"+(prevAnswer?:"")+"\n\nWrite ONLY the document itself. First line: a short clear TITLE in plain words. Then the content arranged like a genius handout: HEADLINES IN FULL CAPS, numbered points under the right headline, sub-points under points, conclusion last if it fits. Remove repetition, fix points sitting under the wrong headline, keep every important fact from the material. No chat talk, no mention of PDF, keys or comparing." else if(screenAsk)t+"\n\nScreen map from my eyes (text, buttons, positions only, no picture):\n"+screenMap.take(3500)+"\nExplain what Administrator is looking at and what to tap, using positions." else t+"\n\n"+mode.second,chats.filter{it.id!=chat.id&&it.msgs.isNotEmpty()}.take(6).joinToString(" | "){c->c.title+": "+c.msgs.takeLast(4).joinToString(" / "){m->(if(m.user)"Administrator: " else "Zenni: ")+m.text.take(160)}}+" Saved knowledge: "+loadKnowledge(ctx).take(3000)+" Live web evidence I searched myself, trust this over old knowledge for current things: "+web+"\n\nMY OWN COMPARISON, results already scored with points, higher is stronger. Compare them, trust the top, and write the final summary in your own arranged words with a clear headline, short points, no rough dumping:\n"+own.evidence,deepSearch||pdfAsk||(pdfAskQ&&(lowT.contains("exam")||lowT.contains("marks")))||(imgMap.isNotBlank()&&imgMap!="NO_TEXT_FOUND")) else null
    steps.addAll(BrainLog.steps)
    if(brain==null&&web.isNotBlank()&&recalled==null)steps.add("Keys did not answer|No API key responded, so I give you my own answer from my own search plus Tavily, arranged by me.")
    val cleanWeb=web.lines().filter{!it.lowercase().contains("youtube")&&!it.lowercase().contains("provided to")}.sortedByDescending{it.startsWith("Wikipedia:")}.firstOrNull()?.substringAfter(" - ","")?.take(400)?:""
    val pdfLocal=when{
     pdfSave->"Saved, Administrator. I broke "+pdfName+" down and saved it in detail, part by part, so future searches can pull any piece offline. This is the only way a PDF enters my memory, because you told me to."
     pdfBring&&lowT.contains("headline")->"Here are the headlines in "+pdfName+", Administrator:\n\n"+pdfHeadlines(pdfText).joinToString("\n"){"\u2022 "+it}.ifBlank{"I found no clear headlines in it."}
     pdfBring&&lowT.contains("how many pages")->pdfName+" has "+pdfText.split("--- PAGE").size.minus(1)+" pages that I read, Administrator."
     pdfBring->"Here it is from "+pdfName+", Administrator. I picked it with my own systems, no key used:\n\n"+pdfPicked.second
     sentPdfText.isNotBlank()&&!pdfAskQ->"I have read "+pdfName+" on your phone, Administrator. It has "+pdfText.split("--- PAGE").size.minus(1)+" pages and "+pdfHeadlines(pdfText).size+" headlines I can see. Ask me to bring out a section, or ask me something from it. I will not save it unless you say save this."
     else->null}
    if(pdfInChat)steps.add("PDF systems|I mapped "+pdfName+" on your phone, read your bubble, and picked: "+pdfPicked.first+". "+if(pdfBring||pdfSave)"No key needed for this." else if(pdfAskQ)"One key plus my web search for accuracy, unless it is exam work." else "Waiting for your instruction.")
    val rawR=pdfLocal?:confirm?:(if(imgMap.isNotBlank()&&imgMap!="NO_TEXT_FOUND"&&brain==null)"I read this from your image on your phone, Administrator:\n\n"+imgMap.lines().filter{it.startsWith("text at")}.joinToString("\n"){it.substringAfter(": ")}+"\n\nMy keys did not answer, so that is the raw text. The image itself was not saved." else null)?:(if(screenAsk&&screenMap.isBlank())"I cannot see your screen yet, Administrator. Turn on Zenni eyes: Settings inside me, then Accessibility, find Zenni and turn her on. Then ask me again from the app you want me to look at." else null)?:dictAnswer?:recalled?:brain?:(if(cleanWeb.isNotBlank())cleanWeb
     else if(needsDeep)(if(groqKey.isBlank()&&openRouterKey.isBlank()&&cloudflareToken.isBlank()&&geminiKey.isBlank())local+"\n\nPaste your API keys in Settings and I will answer for real." else "All keys are down or finished for now, Administrator, and my web search found nothing either. I will answer locally until one returns.")
     else local)
    val cleanR=rawR.replace(Regex("(?s)\\s*(Web:|Wikipedia:)\\s.*$"),"").trim().ifBlank{rawR.take(300)}
    val r=if(n>=1&&brain!=null&&!cleanR.startsWith("Again"))listOf("Again, Administrator, so here it is in my own words: ","You asked this before, so shorter this time: ","Third angle on the same thing: ","Okay, same answer, new styling: ")[minOf(n-1,3)]+cleanR.replaceFirstChar{it.lowercase()} else cleanR
    var finalR=when{
     picIntent.kind=="unclear"->"Pictures of what, Administrator?"
     picOnly&&own.images.isNotEmpty()->"Here you go, Administrator — "+picIntent.subject+"."
     picOnly->"I hunted for pictures of "+picIntent.subject+", Administrator, but none passed my accuracy check. I would rather show none than wrong ones."
     incognito&&confirm==null->own.summary
     brain==null&&own.summary.isNotBlank()&&isFact&&!isCreate->own.summary
     else->r}
    val linkAsk=listOf("link","download","open","watch","video","install","get the app","source","website").any{lowT.contains(it)}
    if(!linkAsk)finalR=finalR.replace(Regex("https?://\\S+"),"").replace(Regex("\\n{3,}"),"\n\n").trim()
    if(pdfAsk&&brain!=null){val docTitle=cleanR.lines().firstOrNull{it.isNotBlank()}?.replace("*","")?.trim()?.take(70)?:"Zenni document"
     val docBody=cleanR.lines().drop(1).joinToString("\n").trim().ifBlank{cleanR}
     val made=makeZenniPdf(ctx,docTitle,docBody)
     if(made!=null){steps.add("Making the PDF|Arranged it clean on your phone: shouting headlines, page numbers"+(if(docBody.length>6000)", contents page because it is long" else ", no contents page because it is short")+". Saved in Downloads/Zenni. I did NOT save its contents to my memory, I only remember in this chat that I made it.")
      finalR="Done, Administrator. Your PDF is ready: "+made.first+".\n\nTap Open PDF below to read it, or Share to send it. It is saved in Downloads, in the Zenni folder. I have not saved what is inside it to my memory.\nPDFURI::"+made.second}
     else{steps.add("Making the PDF|The PDF failed to write on the phone, so I gave you the arranged document in chat instead.");finalR="Administrator, the PDF file failed to write, so here is the arranged document instead:\n\n"+cleanR}}
    if(!incognito&&confirm==null&&recalled==null&&!pdfAsk&&!localStrong&&!isCreate&&finalR.length>40&&!finalR.startsWith("All keys")&&!finalR.contains("could not")&&picIntent.kind=="none"){saveKnowledge(ctx,t,finalR,genChat);steps.add("Saving what I learned|Saved under your question, whoever produced it, so next time I answer from memory offline.")}
    if(gen==(replyGen[genChat]?:0)){val wantImg=picIntent.kind in listOf("clear","context")||listOf("recipe","who is","recommend","best ").any{lowT.contains(it)}
     val picUrls=if(wantImg)own.images.ifEmpty{fetchPictures(if(picIntent.subject.isNotBlank())picIntent.subject else t,tavilyKey,incognito)} else emptyList()
     val webImgs=if(picUrls.isEmpty())emptyList() else if(incognito)picUrls else cachePictures(ctx,genChat,picUrls)
     if(wantImg)steps.add("Hunting pictures|Browsed like a human, only faster: searched \""+cleanSearchQuery(t)+"\", checked each picture title whole-word, kept "+webImgs.size+". "+if(incognito)"Incognito: not saved anywhere." else "Saved only for this chat, auto-deleted after 24 hours.")
     if(finalR.isBlank())finalR=if(wantImg)"Here you go, Administrator." else "Done, Administrator."
      val taskAsk=listOf("how to","how do i","install","download","set up","setup","grant","upload","build","fix","turn on","enable","register","create account","permission").any{lowT.contains(it)}
      if(taskAsk){
       val extracted=finalR.lines().map{it.trim()}.filter{Regex("^\\d+[.)]\\s+.+").containsMatchIn(it)}
        .map{it.replace(Regex("^\\d+[.)]\\s+"),"").replace("**","").trim()}.filter{it.length>8}
       if(extracted.size>=2){
        guideTask=t.take(90);guideSteps=extracted;guideIdx=0;guideStuck=false
        guidePrefs.edit().putString("task",guideTask).putString("steps",extracted.joinToString("\n---\n")).putInt("idx",0).apply()
        steps.add("Guide ready|I turned this into "+extracted.size+" steps for your "+android.os.Build.MODEL+" on Android "+android.os.Build.VERSION.RELEASE+". The Guide button is above your message box. Chat still works.")
        finalR=finalR+"\n\nGuide ready, Administrator. Tap Guide me below and I will walk you through it one step at a time."
       }}
      chat.msgs.add(Msg(finalR,false,deep=brain!=null&&confirm==null,steps=steps.joinToString("\n"),webImages=webImgs.joinToString("\n")));if(voiceOn||repeatAsk)ZenniVoice.speak(if(repeatAsk)r else finalR.substringBefore("\nPDFURI::"))};pending--;pendingChats.remove(genChat);delay(40);if(chat.msgs.isNotEmpty())listState.scrollToItem(chat.msgs.lastIndex,100000)}
 }
 sendRef.value={send(it)}
 ModalNavigationDrawer(drawerState=drawer,gesturesEnabled=true,drawerContent={
  ModalDrawerSheet(Modifier.width(292.dp),drawerContainerColor=if(dark)Color(0xFF2E1B57) else LightBg){
   Column(Modifier.fillMaxSize().padding(18.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){Orb(38.dp);Spacer(Modifier.width(12.dp))
     Text("Zenni",color=accent,fontSize=24.sp,fontFamily=FontFamily.Serif,letterSpacing=4.sp)
     Spacer(Modifier.weight(1f))
     LineIcon("x",muted,Modifier.size(22.dp).clickable{scope.launch{drawer.close()}}.padding(2.dp))}
    Spacer(Modifier.height(12.dp))
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brush.horizontalGradient(listOf(Color(0xFFC9B8FF),Color(0xFF8B5CF6)))).clickable{newChat()}.padding(12.dp),contentAlignment=Alignment.Center){
     Row(verticalAlignment=Alignment.CenterVertically){
      LineIcon("newchat",Color.White,Modifier.size(22.dp));Spacer(Modifier.width(8.dp))
      Text("New Chat",color=Color.White,fontWeight=FontWeight.Bold,fontSize=17.sp)}}
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF241447)).padding(10.dp),verticalAlignment=Alignment.CenterVertically){
     LineIcon("search",muted,Modifier.size(20.dp));Spacer(Modifier.width(8.dp))
     BasicTextField(search,{search=it},Modifier.weight(1f),textStyle=TextStyle(color=Cream,fontSize=16.sp),decorationBox={if(search.isEmpty())Text("Search chats",color=muted);it()})}
    val shown=chats.filter{!it.archived&&(search.isEmpty()||it.title.contains(search,true))}
    LazyColumn(Modifier.weight(1f)){
     val pinned=shown.filter{it.pinned}; val recent=shown.filter{!it.pinned}
     if(pinned.isNotEmpty()){item{Text("P I N N E D",color=muted,fontSize=12.sp,modifier=Modifier.padding(top=12.dp,bottom=6.dp))}
      items(pinned,key={it.id}){c->ChatRow(c,c.id==currentId,fg,{currentId=c.id;scope.launch{drawer.close()}},{if(currentId==c.id){val nxt=chats.firstOrNull{!it.archived&&it.id!=c.id};if(nxt!=null)currentId=nxt.id else newChat(false)}}){deleteChat(c)}}}
     item{Text("R E C E N T",color=muted,fontSize=12.sp,modifier=Modifier.padding(top=12.dp,bottom=6.dp))}
      items(recent,key={it.id}){c->ChatRow(c,c.id==currentId,fg,{currentId=c.id;scope.launch{drawer.close()}},{if(currentId==c.id){val nxt=chats.firstOrNull{!it.archived&&it.id!=c.id};if(nxt!=null)currentId=nxt.id else newChat(false)}}){deleteChat(c)}}
      val arch=chats.filter{it.archived}
      if(arch.isNotEmpty()){
       item{Row(Modifier.fillMaxWidth().clickable{showArch=!showArch}.padding(top=12.dp,bottom=6.dp),verticalAlignment=Alignment.CenterVertically){
        Text("A R C H I V E D  (${arch.size})",color=muted,fontSize=12.sp);Spacer(Modifier.width(8.dp))
        LineIcon(if(showArch)"chevU" else "chevD",muted,Modifier.size(16.dp))}}
       if(showArch)items(arch,key={it.id}){c->ChatRow(c,c.id==currentId,fg,{currentId=c.id;scope.launch{drawer.close()}},{}){deleteChat(c)}}
      }
      item{Text("Long-press a chat to rename, pin, archive, or delete it.",color=muted,fontSize=14.sp,lineHeight=20.sp,modifier=Modifier.padding(top=26.dp,bottom=10.dp))}
    }
    HorizontalDivider(color=Color(0xFF32205C))
    Row(Modifier.fillMaxWidth().clickable{dark=!dark}.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
     LineIcon("paw",accent,Modifier.size(20.dp));Spacer(Modifier.width(12.dp))
     Text("Appearance",color=fg,fontSize=15.sp);Spacer(Modifier.weight(1f));Text(if(dark)"Dark" else "Soft light",color=accent)}
    Row(Modifier.fillMaxWidth().clickable{scope.launch{drawer.close()};showApps=true}.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
     LineIcon("apps",accent,Modifier.size(20.dp));Spacer(Modifier.width(12.dp));Text("Apps",color=fg,fontSize=15.sp)}
    Row(Modifier.fillMaxWidth().clickable{scope.launch{drawer.close()};notifSel.clear();showNotifs=true}.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
     Box{LineIcon("bell",accent,Modifier.size(20.dp))
      val unseen=loadNotifs(ctx).count{!it.seen}
      if(unseen>0)Box(Modifier.align(Alignment.TopEnd).clip(CircleShape).background(Color(0xFFE53935)).padding(horizontal=5.dp,vertical=1.dp)){
       Text(if(unseen>99)"99+" else "$unseen",color=Color.White,fontSize=10.sp,fontWeight=FontWeight.Bold)}}
     Spacer(Modifier.width(12.dp));Text("Notifications",color=fg,fontSize=15.sp)}
    Row(Modifier.fillMaxWidth().clickable{scope.launch{drawer.close()}
      if(!incognito){incognito=true;incogStart=chat.msgs.size;Toast.makeText(ctx,"Incognito laboratory. Only me and the internet. No key, nothing saved.",Toast.LENGTH_LONG).show()}
      else{incognito=false;if(incogStart>=0){while(chat.msgs.size>incogStart)chat.msgs.removeAt(chat.msgs.lastIndex);incogStart=-1}
       Toast.makeText(ctx,"Incognito closed. Nothing from it was saved.",Toast.LENGTH_LONG).show()}}.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
      LineIcon("shield",accent,Modifier.size(20.dp));Spacer(Modifier.width(12.dp))
      Text("Incognito laboratory",color=fg,fontSize=15.sp);Spacer(Modifier.weight(1f));Text(if(incognito)"ON" else "Off",color=accent)}
     Row(Modifier.fillMaxWidth().clickable{scope.launch{drawer.close()};sdPicker.launch(null)}.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
      LineIcon("doc",accent,Modifier.size(20.dp));Spacer(Modifier.width(12.dp))
      Text("SD warehouse",color=fg,fontSize=15.sp);Spacer(Modifier.weight(1f));Text(if(sdTreeUri(ctx)!=null)"Ready" else "Grant folder",color=accent)}
     Row(Modifier.fillMaxWidth().clickable{scope.launch{drawer.close()};showGames=true}.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
      LineIcon("box",accent,Modifier.size(20.dp));Spacer(Modifier.width(12.dp))
      Text("Games with Zenni",color=fg,fontSize=15.sp);Spacer(Modifier.weight(1f));Text("4 games",color=accent)}
     Row(Modifier.fillMaxWidth().clickable{scope.launch{drawer.close()};showSettings=true}.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
     LineIcon("gear",accent,Modifier.size(20.dp));Spacer(Modifier.width(12.dp))
     Text("Settings",color=fg,fontSize=15.sp)}
     Row(Modifier.fillMaxWidth().padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
      LineIcon("shield",accent,Modifier.size(20.dp));Spacer(Modifier.width(12.dp))
      Text("Administrator",color=fg,fontSize=15.sp)}
   }
  }
 }){
  Column(Modifier.fillMaxSize().background(bg).systemBarsPadding().imePadding()){
   Row(Modifier.fillMaxWidth().background(if(dark)Color(0xFF2A1850) else LightPanel).padding(horizontal=14.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
    CircleIcon("menu",if(dark)GoldLight else Color(0xFF2A1850),dark){scope.launch{drawer.open()}};Spacer(Modifier.width(8.dp))
    Orb(48.dp)
    Box(Modifier.width(10.dp)); Text("Zenni",color=accent,fontSize=24.sp,fontFamily=FontFamily.Serif,letterSpacing=10.sp)
    Spacer(Modifier.weight(1f))
    CircleIcon("forgetcat",if(dark)GoldLight else Color(0xFF2A1850),dark){showForget=true};Spacer(Modifier.width(8.dp))
    CircleIcon("newchat",if(dark)GoldLight else Color(0xFF2A1850),dark){newChat()}
   }
   HorizontalDivider(color=Color(0xFF32205C))
   if(incognito){Row(Modifier.fillMaxWidth().background(Color(0xFF0D0D0D)).padding(horizontal=14.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
     Text("INCOGNITO - only me and the internet",color=Color(0xFFD9D9D9),fontSize=13.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
     Text("Save this test",color=Color.White,fontSize=13.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF262626)).clickable{
      val lastQ=chat.msgs.lastOrNull{it.user}?.text?:"";val lastA=chat.msgs.lastOrNull{!it.user}?.text?:""
      if(lastA.isBlank())Toast.makeText(ctx,"Nothing to save yet, Administrator.",Toast.LENGTH_SHORT).show()
      else{val ok=sdWriteTest(ctx,"test_"+System.currentTimeMillis()+".txt","QUESTION:\n"+lastQ+"\n\nZENNI LABORATORY:\n"+lastA)
       Toast.makeText(ctx,if(ok)"Test saved to SD warehouse, tests folder." else "No SD warehouse yet. Grant it in the side menu first.",Toast.LENGTH_LONG).show()}}.padding(horizontal=12.dp,vertical=8.dp))}}
   if(showForget){
    Box(Modifier.fillMaxWidth().padding(14.dp).clip(RoundedCornerShape(20.dp)).background(panel).border(1.dp,Color(0xFF4C3480),RoundedCornerShape(20.dp)).padding(18.dp)){
     Column{
      Text("Forget this chat?",color=fg,fontSize=18.sp,fontWeight=FontWeight.Bold)
      Spacer(Modifier.height(8.dp))
      Text("I will delete this chat and everything I saved from it. Other chats stay.",color=muted,lineHeight=21.sp)
      Spacer(Modifier.height(16.dp))
      Row{
       Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).border(2.dp,Color(0xFF22C55E),RoundedCornerShape(14.dp)).clickable{showForget=false}.padding(vertical=13.dp),contentAlignment=Alignment.Center){Text("Cancel",color=Color(0xFF22C55E),fontWeight=FontWeight.Bold)}
       Spacer(Modifier.width(12.dp))
       Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color(0xFFDC2626)).clickable{showForget=false;forgetChatMemory(ctx,chat.id,chat.msgs.toList());lastImageMap="";input="";deleteChat(chat)}.padding(vertical=13.dp),contentAlignment=Alignment.Center){Text("Continue",color=Color.White,fontWeight=FontWeight.Bold)}
      }}}}
   Box(Modifier.weight(1f).fillMaxWidth()){
    if(chat.msgs.isEmpty()){
     Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
      Orb(150.dp); Spacer(Modifier.height(18.dp))
      Text("Zenni",color=accent,fontSize=44.sp,fontWeight=FontWeight.Bold)
      Text(Lines[chat.line%Lines.size],color=muted,fontSize=16.sp,modifier=Modifier.padding(horizontal=36.dp),textAlign=androidx.compose.ui.text.style.TextAlign.Center)
     }
    } else {
     LazyColumn(state=listState,modifier=Modifier.fillMaxSize().padding(horizontal=14.dp),verticalArrangement=Arrangement.spacedBy(6.dp),contentPadding=PaddingValues(vertical=14.dp)){
      itemsIndexed(chat.msgs){idx,m->
       if(m.user){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
         Box{
          Box(Modifier.widthIn(max=280.dp).clip(RoundedCornerShape(24.dp)).background(if(m.pastedWords>0)Color(0xFF1B0F38) else if(dark)Color(0xFFD9A441) else Color(0xFFC98F2D)).border(1.dp,Color(0xFFF0C978),RoundedCornerShape(24.dp))
           .pointerInput(idx){detectTapGestures(onTap={bubbleMenu=idx},onLongPress={bubbleMenu=idx})}
           .padding(horizontal=16.dp,vertical=12.dp)){
           Column{
            if(m.imageUri.isNotBlank()){val bmp=remember(m.imageUri){try{ctx.contentResolver.openInputStream(Uri.parse(m.imageUri))?.use{BitmapFactory.decodeStream(it)}}catch(e:Exception){null}}
             if(bmp!=null)Image(bmp.asImageBitmap(),contentDescription="Sent image",modifier=Modifier.widthIn(max=248.dp).heightIn(max=300.dp).clip(RoundedCornerShape(16.dp)),contentScale=ContentScale.Fit)
             Spacer(Modifier.height(8.dp))}
            if(m.pastedWords>0)Row(verticalAlignment=Alignment.CenterVertically){
             LineIcon("doc",GoldLight,Modifier.size(26.dp));Spacer(Modifier.width(10.dp))
             Column{Text("Pasted text",color=Cream,fontWeight=FontWeight.Bold);Text("${m.pastedWords} words",color=Muted,fontSize=12.sp)}}
            else Text(m.text,color=Color(0xFF2A1A05),fontSize=textSize.sp)}}
          DropdownMenu(bubbleMenu==idx,{bubbleMenu=null},containerColor=Color(0xFF2E1D57),shape=RoundedCornerShape(20.dp)){
           DropdownMenuItem({Text("Copy",color=Cream)},{bubbleMenu=null
            val cm=ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("zenni",m.text));Toast.makeText(ctx,"Copied",Toast.LENGTH_SHORT).show()},
            leadingIcon={LineIcon("copy",GoldLight,Modifier.size(20.dp))})
           DropdownMenuItem({Text("Edit",color=Cream)},{bubbleMenu=null;editingIndex=idx;if(m.pastedWords>0){pasted=m.text;input=chat.msgs.getOrNull(idx+1)?.takeIf{it.user&&it.pastedWords==0}?.text?:""}else{input=m.text;pasted=""}},
            leadingIcon={LineIcon("newchat",GoldLight,Modifier.size(20.dp))})
          }}}
       } else {
        var open by remember{mutableStateOf(false)}
        Column(Modifier.fillMaxWidth().padding(end=24.dp)){
         Row(Modifier.clickable{open=!open}.padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
          LoadingCat(30.dp,spinning=false);Spacer(Modifier.width(8.dp))
          Text(if(open)"Hide thinking" else "Thought"+(if(m.steps.contains("Found it in my memory"))" · from memory" else if(m.steps.contains("Answering myself"))" · no internet" else if(m.deep)" · checked outside" else " · on the phone")+(if(m.steps.contains("Saving what I learned"))" · saved" else ""),color=muted,fontSize=13.sp)
          Spacer(Modifier.width(4.dp));Text(if(open)"\u2304" else ">",color=muted,fontSize=14.sp)}
         if(open){Column(Modifier.padding(start=38.dp,top=2.dp,bottom=6.dp)){
          val steps=if(m.steps.isNotBlank())m.steps.lines().map{it.substringBefore("|") to it.substringAfter("|","")} else if(m.deep)listOf(
           "Reading your message" to "I read exactly what you sent, including short forms and one-word asks, and worked out what you actually want to know.",
           "Checking what I already know" to "I checked my local brain and my saved knowledge from your past searches first, so I do not ask the keys for something I already learned.",
           "Asking the Deep brain" to "It needed more than local knowledge, so I sent it to Key 1, and if that key failed or finished, I switched silently to Key 2, then Key 3.",
           "Saving what I learned" to "I kept the answer in my saved knowledge on this phone, so next time I can answer from memory and stay consistent.")
          else listOf(
           "Reading your message" to "I read exactly what you sent and matched it against what I know locally.",
           "Answering locally" to "This one did not need the keys, so I answered on the phone itself. No data used.")
          fun stageOf(title:String):String=when{
           title.startsWith("Reading")||title.startsWith("Breaking")||title.startsWith("Choosing")||title.startsWith("Picture")||title.startsWith("Dictionary")->"1 · UNDERSTANDING"
           title.contains("memory",true)||title.startsWith("Found it")->"2 · MY MEMORY"
           title.startsWith("PLACE:")&&!title.contains("Tavily")->"3 · MY OWN SEARCH"
           title.contains("Tavily")||title.contains("web myself")->"4 · TAVILY CHECK"
           title.startsWith("Asking")||title.contains("answered")||title.contains("failed")||title.contains("Keys")||title.contains("Deep")->"5 · API KEY"
           else->"6 · WRITING AND SAVING"}
          var lastStage="";val seenTitles=mutableSetOf<String>()
           for((t,d0) in steps){
            if(!seenTitles.add(t))continue
            val d=d0.replace(Regex("https?://\\S+"),"").take(170)
           val stage=stageOf(t)
           if(stage!=lastStage){lastStage=stage
            Text(stage,color=accent,fontSize=12.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=10.dp,bottom=4.dp))}
           if(t.startsWith("PLACE:")){val place=t.removePrefix("PLACE:")
            val pcol=when(place){"DuckDuckGo"->Color(0xFFDE5833);"DuckDuckGo Images"->Color(0xFFDE5833);"Wikipedia"->Color(0xFF333333);"Tavily"->Color(0xFF7C3AED);"Openverse"->Color(0xFF1B7F5A);"Google"->Color(0xFF4285F4);else->accent}
            Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.padding(top=4.dp,start=6.dp)){
             Box(Modifier.size(24.dp).clip(CircleShape).background(pcol),contentAlignment=Alignment.Center){
              Text(place.take(1),color=Color.White,fontSize=12.sp,fontWeight=FontWeight.Bold)}
             Spacer(Modifier.width(8.dp));Text(place,color=fg,fontSize=13.sp,fontWeight=FontWeight.Bold)}
            Text(d,color=muted,fontSize=12.sp,lineHeight=17.sp,modifier=Modifier.padding(start=38.dp,bottom=6.dp))}
           else{Text("\u2713  "+t,color=fg,fontSize=13.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(start=6.dp))
            Text(d,color=muted,fontSize=12.sp,lineHeight=17.sp,modifier=Modifier.padding(start=20.dp,bottom=6.dp))}}
          Text("\u2713  Done",color=muted,fontSize=12.sp)}}
         Text(richText(m.text.substringBefore("\nPDFURI::")),color=fg,fontSize=textSize.sp,lineHeight=(textSize*1.45f).sp,modifier=Modifier.padding(top=6.dp))
          if(m.webImages.isNotBlank()){
          var bigPic by remember(m.webImages){mutableStateOf<android.graphics.Bitmap?>(null)}
          if(bigPic!=null){Image(bigPic!!.asImageBitmap(),contentDescription="Large image",modifier=Modifier.fillMaxWidth().height(340.dp).padding(top=10.dp).clip(RoundedCornerShape(16.dp)).clickable{bigPic=null},contentScale=ContentScale.Crop)
           Text("Tap picture to close",color=muted,fontSize=11.sp,modifier=Modifier.padding(top=4.dp))}
          Row(Modifier.fillMaxWidth().padding(top=10.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
           for(u in m.webImages.lines().filter{it.isNotBlank()}.take(3)){
            val bmp by produceState<android.graphics.Bitmap?>(null,u){value=withContext(Dispatchers.IO){try{
             val path=u.substringBefore("|");val exp=u.substringAfter("|","0").toLongOrNull()?:0L
             if(exp in 1..System.currentTimeMillis())null
             else if(path.startsWith("http")){val c=URL(path).openConnection() as HttpURLConnection;c.connectTimeout=12000;c.readTimeout=20000;c.setRequestProperty("User-Agent","Mozilla/5.0");BitmapFactory.decodeStream(c.inputStream)}
             else BitmapFactory.decodeFile(path)}catch(e:Exception){null}}}
            if(bmp!=null)Image(bmp!!.asImageBitmap(),contentDescription="Online image",modifier=Modifier.weight(1f).height(150.dp).clip(RoundedCornerShape(14.dp)).clickable{bigPic=bmp},contentScale=ContentScale.Crop)}}}
          Spacer(Modifier.height(6.dp))
         Row(verticalAlignment=Alignment.CenterVertically){
          LineIcon("copy",accent,Modifier.size(16.dp));Spacer(Modifier.width(5.dp))
          Text("Copy",color=accent,fontSize=13.sp,modifier=Modifier.clickable{
           val cm=ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
           cm.setPrimaryClip(ClipData.newPlainText("zenni",m.text));Toast.makeText(ctx,"Copied",Toast.LENGTH_SHORT).show()}.padding(4.dp))
          Spacer(Modifier.width(14.dp))
          LineIcon("speaker",if(speakingIdx==idx)Gold else accent,Modifier.size(18.dp).clickable{if(speakingIdx==idx){ZenniVoice.stop();speakingIdx=null}else{speakingIdx=idx;ZenniVoice.speak(m.text)}}.padding(2.dp))
          Text(if(speakingIdx==idx)" Stop" else " Speak",color=if(speakingIdx==idx)Gold else accent,fontSize=13.sp,modifier=Modifier.clickable{if(speakingIdx==idx){ZenniVoice.stop();speakingIdx=null}else{speakingIdx=idx;ZenniVoice.speak(m.text)}}.padding(4.dp))
          if(m.text.contains("PDFURI::")){val pdfUri=m.text.substringAfter("PDFURI::").trim()
           Text("  Open PDF",color=Gold,fontSize=13.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable{try{ctx.startActivity(Intent(Intent.ACTION_VIEW).apply{setDataAndType(Uri.parse(pdfUri),"application/pdf");addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)})}catch(e:Exception){Toast.makeText(ctx,"No PDF reader found",Toast.LENGTH_SHORT).show()}}.padding(4.dp))
           Text("  Share",color=Gold,fontSize=13.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable{try{ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply{type="application/pdf";putExtra(Intent.EXTRA_STREAM,Uri.parse(pdfUri));addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)},"Share PDF"))}catch(e:Exception){}}.padding(4.dp))}
          Text(if(m.deep)"   D E E P" else "   L O C A L",color=muted,fontSize=12.sp,modifier=Modifier.padding(top=5.dp))}
        }
       }
      }
      if(pendingChats.contains(currentId)){item{Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){LoadingCat(30.dp,spinning=true);Spacer(Modifier.width(8.dp));Text("Thinking",color=muted,fontSize=14.sp)}}}
     }
     val farUp by remember{derivedStateOf{val i=listState.layoutInfo;i.totalItemsCount>0&&(i.visibleItemsInfo.lastOrNull()?.index?:0)<i.totalItemsCount-1}}
     if(farUp){
      Box(Modifier.align(Alignment.BottomEnd).padding(end=16.dp,bottom=12.dp).size(38.dp).clip(CircleShape).background(Panel2).border(1.dp,Gold,CircleShape).clickable{scope.launch{listState.scrollToItem(chat.msgs.lastIndex,100000)}},contentAlignment=Alignment.Center){
       ArrowIcon(false,Gold)}
     }
    }
   }
   Column(Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(32.dp)).background(if(dark)Color(0xFF3A2270) else Color(0xFFC9BBE6)).border(1.dp,Color(0xFF54388F),RoundedCornerShape(32.dp)).padding(14.dp)){
    if(editingIndex!=null){
     Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
      LineIcon("newchat",accent,Modifier.size(18.dp));Spacer(Modifier.width(8.dp))
      Text("Editing message. Send to re-answer.",color=accent,fontSize=13.sp,modifier=Modifier.weight(1f))
      LineIcon("x",muted,Modifier.size(18.dp).clickable{editingIndex=null;input="";pasted=""})}
     Spacer(Modifier.height(10.dp))}
    if(pasted.isNotEmpty()){
     Box(Modifier.width(170.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF170C2E)).padding(16.dp)){
      Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
        LineIcon("doc",GoldLight,Modifier.size(36.dp));Spacer(Modifier.height(14.dp))
        Text("Pasted text",color=Cream,fontWeight=FontWeight.Bold)
       Text("${pasted.trim().split(Regex("\\s+")).size} words",color=Color(0xFFC9BBE6),fontSize=12.sp)}
      Box(Modifier.align(Alignment.TopEnd).size(30.dp).clip(CircleShape).background(Panel2).clickable{pasted=""},contentAlignment=Alignment.Center){
       LineIcon("x",Cream,Modifier.size(15.dp))}}
     Spacer(Modifier.height(10.dp))}
    if(attachedUri!=null){
     Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF170C2E)).padding(10.dp),verticalAlignment=Alignment.CenterVertically){
      val bmp=remember(attachedUri){try{ctx.contentResolver.openInputStream(Uri.parse(attachedUri))?.use{BitmapFactory.decodeStream(it)}}catch(e:Exception){null}}
      if(bmp!=null)Image(bmp.asImageBitmap(),contentDescription="Attached image",modifier=Modifier.size(54.dp).clip(RoundedCornerShape(10.dp)),contentScale=ContentScale.Crop)
      Spacer(Modifier.width(10.dp))
      Text(if(readingImage)"Reading on your phone..." else if(attachedPdfText.isNotBlank())"PDF ready: "+attachedPdfName+". Not saved unless you say save this." else if(attachedMap=="NO_TEXT_FOUND")"No text found in image" else "Image ready. Text read on phone, image will not be saved.",color=Cream,fontSize=13.sp,modifier=Modifier.weight(1f))
      LineIcon("x",Cream,Modifier.size(18.dp).clickable{attachedUri=null;attachedMap="";attachedPdfText="";attachedPdfName=""})}
     Spacer(Modifier.height(10.dp))}
     if(guideSteps.isNotEmpty()&&guideIdx<guideSteps.size){
      Row(Modifier.fillMaxWidth().padding(bottom=10.dp).clip(RoundedCornerShape(16.dp))
       .background(Brush.horizontalGradient(listOf(Color(0xFF8B5CF6),Color(0xFF6D28D9))))
       .clickable{showGuide=true;guideStuck=false}.padding(horizontal=16.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
       Text("➤",color=Color.White,fontSize=18.sp,fontWeight=FontWeight.Bold);Spacer(Modifier.width(10.dp))
       Column(Modifier.weight(1f)){
        Text(if(guideIdx==0)"Guide me" else "Continue guide",color=Color.White,fontSize=16.sp,fontWeight=FontWeight.Bold)
        Text("Step "+(guideIdx+1)+" of "+guideSteps.size+" · "+guideTask,color=Color(0xFFE9E2FF),fontSize=12.sp,maxLines=1)}
       Text("›",color=Color.White,fontSize=22.sp,fontWeight=FontWeight.Bold)}}
     if(showAttach){
     Row(Modifier.fillMaxWidth().padding(bottom=10.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
      Row(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF170C2E)).clickable{showAttach=false;imagePicker.launch("image/*")}.padding(14.dp),verticalAlignment=Alignment.CenterVertically){
       LineIcon("image",GoldLight,Modifier.size(26.dp));Spacer(Modifier.width(10.dp))
       Column{Text("Image",color=Cream,fontWeight=FontWeight.Bold);Text("Photo or screenshot",color=Muted,fontSize=12.sp)}}
      Row(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF170C2E)).clickable{showAttach=false;imagePicker.launch("application/pdf")}.padding(14.dp),verticalAlignment=Alignment.CenterVertically){
       LineIcon("doc",GoldLight,Modifier.size(26.dp));Spacer(Modifier.width(10.dp))
       Column{Text("File",color=Cream,fontWeight=FontWeight.Bold);Text("PDF document",color=Muted,fontSize=12.sp)}}}}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Bottom){
     LineIcon("plus",if(showAttach)Gold else accent,Modifier.size(26.dp).clickable{showAttach=!showAttach}.padding(bottom=8.dp))
     Box(Modifier.width(10.dp))
     BasicTextField(input,{v->
       if(v.length-input.length>60&&v.length>80){val add=if(input.isNotEmpty()&&v.startsWith(input))v.removePrefix(input).trim() else v.trim();pasted=if(pasted.isEmpty())add else pasted+"\n\n"+add}else input=v},
      Modifier.weight(1f).heightIn(min=28.dp,max=110.dp).padding(bottom=8.dp),
      textStyle=TextStyle(color=fg,fontSize=(textSize+1).sp),
      decorationBox={if(input.isEmpty())Text(if(listening)"Listening..." else if(pasted.isEmpty())"Message Zenni" else "Ask Zenni",color=muted,fontSize=17.sp);it()})
     Box(Modifier.width(6.dp))
     Box(Modifier.size(44.dp).clip(CircleShape).background(if(listening)Gold else Color.Transparent).border(1.dp,if(listening)Gold else accent,CircleShape).clickable{toggleMic()},contentAlignment=Alignment.Center){
      LineIcon("mic",if(listening)Color(0xFF1B0F33) else accent,Modifier.size(22.dp))}
     Box(Modifier.width(8.dp))
     Box(Modifier.size(44.dp).clip(CircleShape).background(if(input.isBlank()&&pasted.isEmpty())Color(0xFF4A2E8C) else Gold).clickable{send()},contentAlignment=Alignment.Center){
      ArrowIcon(true,if(input.isBlank()&&pasted.isEmpty())(if(dark)muted else Color(0xFF8B76BE)) else Color(0xFF1B0F33))}}
   }
  }
 }



  if(showGuide&&guideSteps.isNotEmpty()){
   val step=guideSteps.getOrNull(guideIdx)?:""
   val stepLink=Regex("https?://\\S+").find(step)?.value?:""
   fun guideSave(){guidePrefs.edit().putInt("idx",guideIdx).apply()}
   Column(Modifier.fillMaxSize().background(bg).systemBarsPadding().padding(20.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){
     Text("Guide",color=fg,fontSize=24.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
     Text("Close",color=accent,fontWeight=FontWeight.Bold,modifier=Modifier.clickable{showGuide=false}.padding(8.dp))}
    Text(guideTask,color=muted,fontSize=14.sp,modifier=Modifier.padding(top=4.dp))
    Text("Your phone: "+android.os.Build.MODEL+" · Android "+android.os.Build.VERSION.RELEASE,color=muted,fontSize=13.sp,modifier=Modifier.padding(top=2.dp))
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
     for(i in guideSteps.indices){
      Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(if(i<=guideIdx)accent else panel))}}
    Spacer(Modifier.height(10.dp))
    Text("STEP "+(guideIdx+1)+" OF "+guideSteps.size,color=accent,fontSize=13.sp,fontWeight=FontWeight.Bold)
    Spacer(Modifier.height(14.dp))
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(panel).padding(20.dp)){
     Text(step.replace(Regex("https?://\\S+"),"").trim(),color=fg,fontSize=19.sp,lineHeight=27.sp)}
    if(stepLink.isNotBlank()){
     Spacer(Modifier.height(12.dp))
     if(guideConfirmLink==stepLink){
      Text("Leave Zenni and open this link, Administrator?",color=fg,fontSize=15.sp)
      Spacer(Modifier.height(8.dp))
      Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
       Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(accent).clickable{
         guideConfirmLink="";try{ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(stepLink)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}catch(e:Exception){Toast.makeText(ctx,"That link would not open.",Toast.LENGTH_SHORT).show()}
        }.padding(vertical=13.dp),contentAlignment=Alignment.Center){Text("Yes, open it",color=Color.White,fontWeight=FontWeight.Bold)}
       Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(panel).clickable{guideConfirmLink=""}.padding(vertical=13.dp),contentAlignment=Alignment.Center){
        Text("No, stay",color=fg,fontWeight=FontWeight.Bold)}}}
     } else {
      Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(panel).clickable{guideConfirmLink=stepLink}.padding(vertical=13.dp),contentAlignment=Alignment.Center){
       Text("Open the link for this step",color=accent,fontWeight=FontWeight.Bold)}}
    if(guideStuck){
     Spacer(Modifier.height(14.dp))
     Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF241447)).padding(16.dp)){
      Column{
       Text("Simpler, Administrator:",color=accent,fontWeight=FontWeight.Bold,fontSize=15.sp)
       Text(step.substringBefore(". ")+". Do only that, then look at your screen.",color=fg,fontSize=15.sp,lineHeight=21.sp,modifier=Modifier.padding(top=6.dp))
       Text("If your screen looks different, close this and tell me what you see, or send a screenshot. I will adjust the step instead of repeating it.",color=muted,fontSize=14.sp,lineHeight=20.sp,modifier=Modifier.padding(top=8.dp))}}}
    Spacer(Modifier.weight(1f))
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
     Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(panel).clickable{guideStuck=!guideStuck}.padding(vertical=15.dp),contentAlignment=Alignment.Center){
      Text("Stuck",color=fg,fontWeight=FontWeight.Bold)}
     Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(panel).clickable{
       if(guideIdx+1<guideSteps.size){guideIdx=guideIdx+1;guideStuck=false;guideSave()}
      }.padding(vertical=15.dp),contentAlignment=Alignment.Center){
      Text("Skip",color=fg,fontWeight=FontWeight.Bold)}
     Box(Modifier.weight(1.4f).clip(RoundedCornerShape(16.dp)).background(accent).clickable{
       if(guideIdx+1>=guideSteps.size){
        guideSteps=emptyList<String>();guideIdx=0;guideTask="";showGuide=false
        guidePrefs.edit().clear().apply()
        chat.msgs.add(Msg("Guide finished, Administrator. Every step done. If something still does not work, tell me what your screen shows and I will check that part.",false))
       } else {guideIdx=guideIdx+1;guideStuck=false;guideSave()}
      }.padding(vertical=15.dp),contentAlignment=Alignment.Center){
      Text(if(guideIdx+1>=guideSteps.size)"Finish" else "Done, next",color=Color.White,fontWeight=FontWeight.Bold)}}
   }
  }
  if(showGames){
   val gprefs=ctx.getSharedPreferences("zenni_games",Context.MODE_PRIVATE)
   var board by remember{mutableStateOf(List(9){""})}
   var level by remember{mutableStateOf(gprefs.getString("ttt_level","Normal")?:"Normal")}
   var wins by remember{mutableStateOf(gprefs.getInt("ttt_wins",0))}
   var losses by remember{mutableStateOf(gprefs.getInt("ttt_losses",0))}
   var draws by remember{mutableStateOf(gprefs.getInt("ttt_draws",0))}
   var cursorCell by remember{mutableStateOf(-1)}
   var thinking by remember{mutableStateOf(false)}
   var status by remember{mutableStateOf("Your move, Administrator. You are X.")}
   val winner=tttWinner(board)
   fun saveScore(){gprefs.edit().putInt("ttt_wins",wins).putInt("ttt_losses",losses).putInt("ttt_draws",draws).putString("ttt_level",level).apply()}
   fun finishCheck(b:List<String>):Boolean{
    return when(tttWinner(b)){
     "X"->{wins++;status="You win, Administrator. Clean line. Again?";saveScore();true}
     "O"->{losses++;status="I win this one, Administrator. My paw was faster.";saveScore();true}
     "draw"->{draws++;status="Draw, Administrator. Neither of us blinked.";saveScore();true}
     else->false}}
   Column(Modifier.fillMaxSize().background(bg).systemBarsPadding().padding(18.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){
     Text("Games with Zenni",color=fg,fontSize=24.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
     Text("Close",color=accent,fontWeight=FontWeight.Bold,modifier=Modifier.clickable{showGames=false}.padding(8.dp))}

     Spacer(Modifier.height(6.dp))
     Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
      for((id,label) in listOf("list" to "List","ttt" to "Tic-tac-toe","memory" to "Memory","gomoku" to "Gomoku","rps" to "RPS")){
       Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if(gameTab==id)accent else panel).clickable{gameTab=id}.padding(horizontal=10.dp,vertical=8.dp)){
        Text(label,color=if(gameTab==id)Color.White else fg,fontSize=12.sp,fontWeight=FontWeight.Bold)}}}
     Spacer(Modifier.height(14.dp))
     if(gameTab=="list"){
      Text("Pick one, Administrator. Or just say its name in chat.",color=muted,fontSize=15.sp)
      Spacer(Modifier.height(14.dp))
      for((id,name,desc) in listOf(
       Triple("ttt","Tic-tac-toe","You are X, I am O. Easy, Normal, or Unbeatable."),
       Triple("memory","Memory match","Flip cards, find pairs. I remember cards I have seen."),
       Triple("gomoku","Gomoku","Five in a row on a 9x9 board. I block and build."),
       Triple("rps","Rock paper scissors","Instant rounds. I learn your habits, so vary it."))){
       Box(Modifier.fillMaxWidth().padding(bottom=10.dp).clip(RoundedCornerShape(18.dp)).background(panel).clickable{gameTab=id}.padding(16.dp)){
        Column{Text(name,color=fg,fontSize=18.sp,fontWeight=FontWeight.Bold)
         Text(desc,color=muted,fontSize=14.sp,modifier=Modifier.padding(top=4.dp))}}}
     } else if(gameTab=="memory"){
      val symbols=listOf("★","●","▲","◆","♥","✿")
      var deck by remember{mutableStateOf((symbols+symbols).shuffled())}
      var flipped by remember{mutableStateOf(listOf<Int>())}
      var matched by remember{mutableStateOf(setOf<Int>())}
      var seenCards by remember{mutableStateOf(mapOf<Int,String>())}
      var uScore by remember{mutableStateOf(0)}; var zScore by remember{mutableStateOf(0)}
      var mBusy by remember{mutableStateOf(false)}; var mCursor by remember{mutableStateOf(-1)}
      var mMsg by remember{mutableStateOf("Your turn, Administrator. Flip two cards.")}
      Text("MEMORY MATCH",color=accent,fontSize=14.sp,fontWeight=FontWeight.Bold)
      Text(mMsg,color=muted,fontSize=15.sp,modifier=Modifier.padding(top=6.dp))
      Spacer(Modifier.height(14.dp))
      Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
       for(r in 0..2){Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        for(c in 0..3){val i=r*4+c;val up=i in flipped||i in matched
         Box(Modifier.size(74.dp).clip(RoundedCornerShape(16.dp)).background(if(i in matched)Color(0xFF14532D) else if(mCursor==i)Color(0xFF5B21B6) else panel)
          .border(2.dp,if(mCursor==i)Color.White else accent.copy(alpha=0.4f),RoundedCornerShape(16.dp))
          .clickable{
           if(!mBusy&&!up&&flipped.size<2){
            seenCards=seenCards+(i to deck[i]);val f=flipped+i;flipped=f
            if(f.size==2){mBusy=true
             scope.launch{delay(800)
              if(deck[f[0]]==deck[f[1]]){matched=matched+f;uScore++;flipped=emptyList();mBusy=false
               mMsg=if(matched.size>=12)"Finished. You $uScore, me $zScore." else "Pair. Yours. Go again."}
              else{flipped=emptyList();mMsg="No pair. My turn, watch the cursor..."
               delay(600)
               val known=seenCards.entries.filter{it.key !in matched}.groupBy({it.value},{it.key}).values.firstOrNull{it.size>=2}
               val picks=if(known!=null)known.take(2) else (0..11).filter{it !in matched}.shuffled().take(2)
               mCursor=picks[0];delay(650);flipped=listOf(picks[0]);seenCards=seenCards+(picks[0] to deck[picks[0]])
               delay(550);mCursor=picks[1];delay(650);flipped=picks;seenCards=seenCards+(picks[1] to deck[picks[1]])
               delay(850);mCursor=-1
               if(deck[picks[0]]==deck[picks[1]]){matched=matched+picks;zScore++;mMsg=if(matched.size>=12)"Finished. You $uScore, me $zScore." else "My pair. I remembered. Your turn."}
               else mMsg="No pair for me either. Your turn."
               flipped=emptyList();mBusy=false}}}}},
          contentAlignment=Alignment.Center){
          Text(if(up)deck[i] else "?",color=if(up)Color(0xFFF0C978) else muted,fontSize=30.sp,fontWeight=FontWeight.Bold)
          if(mCursor==i)Text("➤",color=Color.White,fontSize=22.sp,modifier=Modifier.align(Alignment.TopStart).padding(4.dp))}}}}}
      Spacer(Modifier.height(16.dp))
      Text("You $uScore   ·   Zenni $zScore",color=fg,fontSize=16.sp,fontWeight=FontWeight.Bold)
      Spacer(Modifier.height(12.dp))
      Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(accent).clickable{
        deck=(symbols+symbols).shuffled();flipped=emptyList();matched=emptySet();seenCards=emptyMap();uScore=0;zScore=0;mBusy=false;mCursor=-1;mMsg="New cards, Administrator. Your turn."}.padding(vertical=14.dp),contentAlignment=Alignment.Center){
       Text("New game",color=Color.White,fontWeight=FontWeight.Bold)}
     } else if(gameTab=="gomoku"){
      var gBoard by remember{mutableStateOf(List(81){""})}
      var gBusy by remember{mutableStateOf(false)}; var gCursor by remember{mutableStateOf(-1)}
      var gMsg by remember{mutableStateOf("Five in a row wins, Administrator. You are gold.")}
      fun gWin(b:List<String>,who:String):Boolean{
       val dirs=listOf(1 to 0,0 to 1,1 to 1,1 to -1)
       for(y in 0..8)for(x in 0..8){if(b[y*9+x]!=who)continue
        for((dx,dy) in dirs){var n=0;for(k in 0..4){val nx=x+dx*k;val ny=y+dy*k
         if(nx in 0..8&&ny in 0..8&&b[ny*9+nx]==who)n++ else break}
         if(n>=5)return true}}
       return false}
      fun gScore(b:List<String>,i:Int,who:String):Int{
       val x=i%9;val y=i/9;var total=0
       for((dx,dy) in listOf(1 to 0,0 to 1,1 to 1,1 to -1)){
        var n=1;for(sgn in listOf(1,-1)){var k=1
         while(true){val nx=x+dx*k*sgn;val ny=y+dy*k*sgn
          if(nx in 0..8&&ny in 0..8&&b[ny*9+nx]==who){n++;k++}else break}}
        total+=when(n){5->100000;4->10000;3->1000;2->100;else->10}}
       return total}
      Text("GOMOKU",color=accent,fontSize=14.sp,fontWeight=FontWeight.Bold)
      Text(gMsg,color=muted,fontSize=15.sp,modifier=Modifier.padding(top=6.dp))
      Spacer(Modifier.height(14.dp))
      Column(verticalArrangement=Arrangement.spacedBy(3.dp)){
       for(y in 0..8){Row(horizontalArrangement=Arrangement.spacedBy(3.dp)){
        for(x in 0..8){val i=y*9+x;val v=gBoard[i]
         Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(if(gCursor==i)Color(0xFF5B21B6) else panel)
          .border(1.dp,accent.copy(alpha=0.3f),RoundedCornerShape(9.dp))
          .clickable{
           if(!gBusy&&v.isEmpty()&&!gWin(gBoard,"X")&&!gWin(gBoard,"O")){
            val b1=gBoard.toMutableList();b1[i]="X";gBoard=b1
            if(gWin(b1,"X"))gMsg="Five. You win, Administrator."
            else{gBusy=true;gMsg="My move. Watch the cursor..."
             scope.launch{delay(550)
              val empty=(0..80).filter{b1[it].isEmpty()}
              val mv=empty.maxByOrNull{gScore(b1,it,"O")*2+gScore(b1,it,"X")}?:-1
              if(mv>=0){gCursor=mv;delay(700);val b2=b1.toMutableList();b2[mv]="O";gBoard=b2
               gMsg=if(gWin(b2,"O"))"Five for me, Administrator." else listOf("Placed. Your move.","There. Block that.","Stone down. Go on.").random()
               delay(300);gCursor=-1}
              gBusy=false}}}},
          contentAlignment=Alignment.Center){
          if(v.isNotEmpty())Box(Modifier.size(24.dp).clip(CircleShape).background(if(v=="X")Color(0xFFF0C978) else accent))
          if(gCursor==i)Text("➤",color=Color.White,fontSize=16.sp,modifier=Modifier.align(Alignment.TopStart))}}}}}
      Spacer(Modifier.height(14.dp))
      Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(accent).clickable{
        gBoard=List(81){""};gBusy=false;gCursor=-1;gMsg="New board, Administrator. You start."}.padding(vertical=14.dp),contentAlignment=Alignment.Center){
       Text("New game",color=Color.White,fontWeight=FontWeight.Bold)}
     } else if(gameTab=="rps"){
      var rMsg by remember{mutableStateOf("Pick one, Administrator. I am watching your habits.")}
      var rYou by remember{mutableStateOf("")}; var rMe by remember{mutableStateOf("")}
      var rWins by remember{mutableStateOf(gprefs.getInt("rps_wins",0))}
      var rLoss by remember{mutableStateOf(gprefs.getInt("rps_losses",0))}
      var rDraw by remember{mutableStateOf(gprefs.getInt("rps_draws",0))}
      Text("ROCK PAPER SCISSORS",color=accent,fontSize=14.sp,fontWeight=FontWeight.Bold)
      Text(rMsg,color=muted,fontSize=15.sp,modifier=Modifier.padding(top=6.dp))
      Spacer(Modifier.height(20.dp))
      if(rYou.isNotEmpty()){
       Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
        Column(horizontalAlignment=Alignment.CenterHorizontally){Text(rYou,fontSize=52.sp);Text("You",color=muted)}
        Column(horizontalAlignment=Alignment.CenterHorizontally){Text(rMe,fontSize=52.sp);Text("Zenni",color=muted)}}
       Spacer(Modifier.height(20.dp))}
      Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
       for((name,icon) in listOf("rock" to "✊","paper" to "✋","scissors" to "✌")){
        Box(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(panel).clickable{
          val counts=listOf("rock","paper","scissors").map{it to gprefs.getInt("rps_"+it,0)}
          gprefs.edit().putInt("rps_"+name,gprefs.getInt("rps_"+name,0)+1).apply()
          val favourite=counts.maxByOrNull{it.second}?.first?:"rock"
          val counter=when(favourite){"rock"->"paper";"paper"->"scissors";else->"rock"}
          val mine=if(kotlin.random.Random.nextFloat()<0.55f)counter else listOf("rock","paper","scissors").random()
          rYou=icon;rMe=when(mine){"rock"->"✊";"paper"->"✋";else->"✌"}
          val beats=mapOf("rock" to "scissors","paper" to "rock","scissors" to "paper")
          when{name==mine->{rDraw++;rMsg="Draw. Same paw."}
           beats[name]==mine->{rWins++;rMsg="You win that one, Administrator."}
           else->{rLoss++;rMsg="Mine. I read you."}}
          gprefs.edit().putInt("rps_wins",rWins).putInt("rps_losses",rLoss).putInt("rps_draws",rDraw).apply()
         }.padding(vertical=18.dp),contentAlignment=Alignment.Center){
         Column(horizontalAlignment=Alignment.CenterHorizontally){Text(icon,fontSize=36.sp)
          Text(name,color=fg,fontSize=13.sp,fontWeight=FontWeight.Bold)}}}}
      Spacer(Modifier.height(18.dp))
      Text("You $rWins   ·   Zenni $rLoss   ·   Draws $rDraw",color=fg,fontSize=16.sp,fontWeight=FontWeight.Bold)
     } else {
     Text("TIC-TAC-TOE",color=accent,fontSize=14.sp,fontWeight=FontWeight.Bold)
    Text(status,color=muted,fontSize=15.sp,lineHeight=21.sp,modifier=Modifier.padding(top=6.dp))
    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
     for(lv in listOf("Easy","Normal","Unbeatable")){
      Box(Modifier.clip(RoundedCornerShape(14.dp)).background(if(level==lv)accent else panel).clickable{level=lv;saveScore()}.padding(horizontal=14.dp,vertical=9.dp)){
       Text(lv,color=if(level==lv)Color.White else fg,fontSize=13.sp,fontWeight=FontWeight.Bold)}}}
    Spacer(Modifier.height(18.dp))
    Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){
     Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
      for(r in 0..2){
       Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        for(c in 0..2){
         val i=r*3+c;val v=board[i]
         Box(Modifier.size(96.dp).clip(RoundedCornerShape(20.dp))
          .background(if(cursorCell==i)Color(0xFF5B21B6) else panel)
          .border(2.dp,if(cursorCell==i)Color.White else accent.copy(alpha=0.45f),RoundedCornerShape(20.dp))
          .clickable{
           if(!thinking&&winner.isEmpty()&&v.isEmpty()){
            val b1=board.toMutableList();b1[i]="X";board=b1;cursorCell=-1
            if(!finishCheck(b1)){
             thinking=true;status="My turn. Watch the cursor..."
             scope.launch{
              delay(650)
              val mv=tttMove(b1,level)
              if(mv>=0){cursorCell=mv;delay(750)
               val b2=b1.toMutableList();b2[mv]="O";board=b2
               if(!finishCheck(b2))status=listOf("Your move, Administrator.","Placed. Your turn.","There. What is your answer?","O is down. Go on.").random()
               delay(350);cursorCell=-1}
              thinking=false}}}},
          contentAlignment=Alignment.Center){
          if(v.isNotEmpty())Text(v,color=if(v=="X")Color(0xFFF0C978) else accent,fontSize=44.sp,fontWeight=FontWeight.Bold)
          if(cursorCell==i)Text("➤",color=Color.White,fontSize=30.sp,modifier=Modifier.align(Alignment.TopStart).padding(6.dp))
         }}}}}}
    Spacer(Modifier.height(20.dp))
    Text("You $wins   ·   Zenni $losses   ·   Draws $draws",color=fg,fontSize=16.sp,fontWeight=FontWeight.Bold)
    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
     Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(accent).clickable{
       board=List(9){""};cursorCell=-1;thinking=false;status="New board, Administrator. You are X, you start."}.padding(vertical=14.dp),contentAlignment=Alignment.Center){
      Text("New game",color=Color.White,fontWeight=FontWeight.Bold)}
     Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(panel).clickable{
       if(!thinking){board=List(9){""};thinking=true;status="I start this time. Watch the cursor..."
        scope.launch{delay(600);val mv=listOf(0,2,4,6,8).random();cursorCell=mv;delay(750)
         val b=MutableList(9){""};b[mv]="O";board=b;status="Placed. Your move, Administrator."
         delay(350);cursorCell=-1;thinking=false}}}.padding(vertical=14.dp),contentAlignment=Alignment.Center){
      Text("Zenni starts",color=fg,fontWeight=FontWeight.Bold)}}
    Spacer(Modifier.height(18.dp))
     }
    
   }
  }
  if(showApps){
  ModalBottomSheet(onDismissRequest={showApps=false},containerColor=if(dark)Color(0xFF2B1C4E) else Color(0xFFBFAEDD)){
   val apps=remember(showApps,aliasTick){launchableApps(ctx)}
   Column(Modifier.fillMaxWidth().padding(horizontal=20.dp).padding(bottom=24.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){
     Text("Apps",color=accent,fontSize=26.sp,fontFamily=FontFamily.Serif)
     Spacer(Modifier.weight(1f));LineIcon("x",fg,Modifier.size(22.dp).clickable{showApps=false})}
    Spacer(Modifier.height(6.dp))
    Text("Tap an app to open it. Pencil gives it your own names. Say open cat, and cat opens. The real name always still works.",color=muted,fontSize=13.sp)
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF241447)).padding(14.dp),verticalAlignment=Alignment.CenterVertically){
     LineIcon("search",muted,Modifier.size(20.dp));Spacer(Modifier.width(8.dp))
     BasicTextField(appSearch,{appSearch=it},Modifier.weight(1f),textStyle=TextStyle(color=Cream,fontSize=16.sp),decorationBox={if(appSearch.isEmpty())Text("Search apps or your names",color=muted);it()})}
    Spacer(Modifier.height(10.dp))
    val shownApps=apps.filter{appSearch.isEmpty()||it.label.contains(appSearch,true)||aliasesFor(ctx,it.pkg).any{a->a.contains(appSearch,true)}}
    LazyColumn(Modifier.heightIn(max=520.dp)){
     items(shownApps,key={it.pkg}){app->
      val aliases=aliasesFor(ctx,app.pkg)
      Column(Modifier.fillMaxWidth().padding(vertical=6.dp)){
       Row(verticalAlignment=Alignment.CenterVertically){
        val bmp=remember(app.pkg){try{val d=ctx.packageManager.getApplicationIcon(app.pkg);val b=android.graphics.Bitmap.createBitmap(96,96,android.graphics.Bitmap.Config.ARGB_8888);val c=android.graphics.Canvas(b);d.setBounds(0,0,96,96);d.draw(c);b.asImageBitmap()}catch(e:Exception){null}}
        if(bmp!=null)Image(bmp,null,Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)))
        else Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF3B2570)),contentAlignment=Alignment.Center){Text(app.label.take(1),color=Cream,fontWeight=FontWeight.Bold)}
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).clickable{showApps=false;openPkg(ctx,app.pkg,app.label)}){
         Text(app.label,color=fg,fontSize=16.sp,fontWeight=FontWeight.Bold)
         if(aliases.isNotEmpty())Text("Your names: "+aliases.joinToString(", "),color=accent,fontSize=13.sp)}
        LineIcon("edit",accent,Modifier.size(22.dp).clickable{renamePkg=if(renamePkg==app.pkg)null else app.pkg;aliasInput=""}.padding(2.dp))}
       if(renamePkg==app.pkg){
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment=Alignment.CenterVertically){
         Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF241447)).padding(12.dp)){
          BasicTextField(aliasInput,{aliasInput=it},Modifier.fillMaxWidth(),textStyle=TextStyle(color=Cream,fontSize=15.sp),decorationBox={if(aliasInput.isEmpty())Text("New name, e.g. cat",color=muted);it()})}
         Spacer(Modifier.width(10.dp))
         Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Gold).clickable{
          val nm=aliasInput.trim().lowercase()
          if(nm.isNotBlank()){
           val taken=allAliases(ctx)[nm]
           if(taken!=null&&taken!=app.pkg)Toast.makeText(ctx,"That name already opens another app",Toast.LENGTH_LONG).show()
           else{val cur=aliasesFor(ctx,app.pkg).toMutableList();if(!cur.contains(nm))cur.add(nm)
            aliasPrefs(ctx).edit().putString(app.pkg,cur.joinToString("\n")).apply();aliasInput="";aliasTick++
            Toast.makeText(ctx,"Say: open "+nm,Toast.LENGTH_SHORT).show()}}
         }.padding(horizontal=16.dp,vertical=12.dp)){Text("Add",color=Color(0xFF2A1A05),fontWeight=FontWeight.Bold)}}
        if(aliases.isNotEmpty()){
         Spacer(Modifier.height(8.dp))
         Row(Modifier.horizontalScroll(rememberScrollState())){
          for(a in aliases){
           Box(Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF3B2570)).clickable{
            val cur=aliasesFor(ctx,app.pkg).filter{it!=a};aliasPrefs(ctx).edit().putString(app.pkg,cur.joinToString("\n")).apply();aliasTick++
           }.padding(horizontal=12.dp,vertical=8.dp)){Text(a+"  x",color=Cream,fontSize=13.sp)}
           Spacer(Modifier.width(8.dp))}}}
        Text("Tap a name above to remove it.",color=muted,fontSize=12.sp)
       }
      }
     }
    }
   }
  }
 }

 if(showNotifs){
  ModalBottomSheet(onDismissRequest={showNotifs=false},containerColor=if(dark)Color(0xFF2B1C4E) else Color(0xFFBFAEDD)){
   val notifs=remember(notifTick,showNotifs){loadNotifs(ctx)}
   Column(Modifier.fillMaxWidth().padding(horizontal=20.dp).padding(bottom=24.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){
     Text("Notifications",color=accent,fontSize=26.sp,fontFamily=FontFamily.Serif)
     Spacer(Modifier.weight(1f))
     LineIcon("x",fg,Modifier.size(22.dp).clickable{showNotifs=false})}
    Spacer(Modifier.height(6.dp))
    Text("Only Zenni's own messages. Seen here only clears my side; your top bar stays untouched.",color=muted,fontSize=13.sp)
    Spacer(Modifier.height(14.dp))
    if(false){
     Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Gold).clickable{
      try{ctx.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))}catch(e:Exception){
       try{ctx.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))}catch(e2:Exception){}}}.padding(16.dp),contentAlignment=Alignment.Center){
      Text("Switch on Notification Access for Zenni",color=Color(0xFF2A1A05),fontWeight=FontWeight.Bold)}
     Spacer(Modifier.height(10.dp))
     Text("One time only. Without it Android will not let her read your notifications to list them.",color=muted,fontSize=13.sp)
    }else if(notifs.isEmpty()){
     Text("Nothing here yet, Administrator. Only my own messages appear here: greetings, reminders and alarms. Nothing from other apps.",color=muted,modifier=Modifier.padding(vertical=18.dp))
    }else{
     Row(verticalAlignment=Alignment.CenterVertically){
      val allSel=notifs.isNotEmpty()&&notifSel.size>=notifs.size
      Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(if(allSel)Gold else Panel2).border(1.dp,Gold,RoundedCornerShape(9.dp)).clickable{
       if(allSel)notifSel.clear() else{notifSel.clear();notifSel.addAll(notifs.map{it.key})}},contentAlignment=Alignment.Center){
       if(allSel)LineIcon("check",Color(0xFF2A1A05),Modifier.size(20.dp)) else LineIcon("box",GoldLight,Modifier.size(20.dp))}
      Spacer(Modifier.width(10.dp))
      Text(if(notifSel.isEmpty())"Long-press to choose" else "${notifSel.size} chosen",color=muted,fontSize=13.sp)
      Spacer(Modifier.weight(1f))
      Box(Modifier.clip(RoundedCornerShape(14.dp)).background(if(notifSel.isEmpty())Panel2 else Color(0xFF1E7A3C)).clickable{
       if(notifSel.isNotEmpty()){
        val list=loadNotifs(ctx);list.forEach{if(it.key in notifSel)it.seen=true};saveNotifs(ctx,list)
        notifSel.clear();notifTick++}}.padding(horizontal=14.dp,vertical=10.dp)){
       Text("SEEN",color=if(notifSel.isEmpty())muted else Color.White,fontWeight=FontWeight.Bold)}
      Spacer(Modifier.width(8.dp))
      Box(Modifier.clip(RoundedCornerShape(14.dp)).background(if(notifSel.isEmpty())Panel2 else Color(0xFFB3261E)).clickable{
       if(notifSel.isNotEmpty()){
        val list=loadNotifs(ctx).filter{it.key !in notifSel}.toMutableList();saveNotifs(ctx,list)
        notifSel.clear();notifTick++}}.padding(horizontal=14.dp,vertical=10.dp)){
       Text("DELETE",color=if(notifSel.isEmpty())muted else Color.White,fontWeight=FontWeight.Bold)}}
     Spacer(Modifier.height(12.dp))
     LazyColumn(Modifier.heightIn(max=460.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
      items(notifs,key={it.key}){n->
       val chosen=n.key in notifSel
       Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if(chosen)Color(0xFF4A2E85) else panel)
        .border(1.dp,if(chosen)Gold else Color.Transparent,RoundedCornerShape(16.dp))
        .pointerInput(n.key){detectTapGestures(
         onTap={if(notifSel.isNotEmpty()){if(chosen)notifSel.remove(n.key) else notifSel.add(n.key)}
          else{val list=loadNotifs(ctx);list.forEach{if(it.key==n.key)it.seen=true};saveNotifs(ctx,list);notifTick++}},
         onLongPress={if(!chosen)notifSel.add(n.key)})}
        .padding(14.dp),verticalAlignment=Alignment.CenterVertically){
        if(notifSel.isNotEmpty()){
         Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(if(chosen)Gold else Panel2).border(1.dp,Gold,RoundedCornerShape(7.dp)),contentAlignment=Alignment.Center){
          if(chosen)LineIcon("check",Color(0xFF2A1A05),Modifier.size(16.dp))}
         Spacer(Modifier.width(12.dp))}
        val npId=remember(n.key){ctx.resources.getIdentifier(zenniPicName(0,n.title+" "+n.text),"drawable",ctx.packageName)}
         if(npId!=0){val nb=remember(npId){try{BitmapFactory.decodeResource(ctx.resources,npId)}catch(e:Exception){null}}
          if(nb!=null){Image(nb.asImageBitmap(),contentDescription="Zenni",modifier=Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)),contentScale=ContentScale.Crop);Spacer(Modifier.width(12.dp))}}
         Column(Modifier.weight(1f)){
          Text(n.app,color=accent,fontSize=12.sp,fontWeight=FontWeight.Bold)
         if(n.title.isNotBlank())Text(n.title,color=fg,fontWeight=FontWeight.Bold,maxLines=2,overflow=TextOverflow.Ellipsis)
         if(n.text.isNotBlank())Text(n.text,color=muted,fontSize=14.sp,maxLines=3,overflow=TextOverflow.Ellipsis)}
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment=Alignment.End){
         Text(clockLabel(n.at),color=muted,fontSize=11.sp)
         if(n.seen)Text("SEEN",color=Color(0xFF3DDC74),fontSize=11.sp,fontWeight=FontWeight.Bold)
         else Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFFE53935)))}}
      }
     }
    }
   }
  }
 }
 if(showSettings){
  ModalBottomSheet(onDismissRequest={showSettings=false},containerColor=if(dark)Color(0xFF2B1C4E) else Color(0xFFBFAEDD)){
   Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp)){
    Row{Text("Settings",color=accent,fontSize=28.sp,fontFamily=FontFamily.Serif);Spacer(Modifier.weight(1f))
     LineIcon("x",fg,Modifier.size(22.dp).clickable{showSettings=false})}
    Spacer(Modifier.height(22.dp)); Text("Z E N N I   E Y E S",color=muted,fontSize=12.sp); Spacer(Modifier.height(8.dp))
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Gold).clickable{try{ctx.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))}catch(e:Exception){}}.padding(14.dp)){Text("Turn on Zenni eyes in Accessibility",color=Color(0xFF2A1850),fontWeight=FontWeight.Bold)}
    Text("Find Zenni in the list and turn her on. Then ask: look at my screen. She reads text and buttons only, no picture leaves your phone.",color=muted,fontSize=12.sp)
    Spacer(Modifier.height(22.dp)); Text("P E R M I S S I O N S",color=muted,fontSize=12.sp); Spacer(Modifier.height(8.dp))
    run{
     fun granted(p:String)=ctx.checkSelfPermission(p)==android.content.pm.PackageManager.PERMISSION_GRANTED
     val eyesOn=(android.provider.Settings.Secure.getString(ctx.contentResolver,android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)?:"").contains(ctx.packageName)
     val assistantOn=try{if(Build.VERSION.SDK_INT>=29){val rm=ctx.getSystemService(android.app.role.RoleManager::class.java);rm.isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT)}else false}catch(e:Exception){false}
     val rows=listOf(
      Triple("Microphone","Talking to her, wake word later",granted("android.permission.RECORD_AUDIO")),
      Triple("Notifications","Her chime, greetings, reminders",Build.VERSION.SDK_INT<33||granted("android.permission.POST_NOTIFICATIONS")),
      Triple("Photos","Sending her images to read",Build.VERSION.SDK_INT<33||granted("android.permission.READ_MEDIA_IMAGES")),
      Triple("Zenni Eyes","Accessibility, she reads your screen",eyesOn),
      Triple("Display over other apps","Her side icon and glass circle over other apps",android.provider.Settings.canDrawOverlays(ctx)),
      Triple("Default assistant","She answers as your phone assistant, later",assistantOn),
      Triple("Notification Access","She lists your notifications in the side menu",notifAccessOn(ctx)))
     Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(panel).padding(horizontal=16.dp,vertical=6.dp)){
      rows.forEachIndexed{idx,row->
       Row(Modifier.fillMaxWidth().clickable{try{when(idx){
         3->ctx.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
         4->ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+ctx.packageName)))
         6->ctx.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
         5->{if(Build.VERSION.SDK_INT>=29){val rm=ctx.getSystemService(android.app.role.RoleManager::class.java);ctx.startActivity(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_ASSISTANT))}else ctx.startActivity(Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS))}
         else->ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+ctx.packageName)))}}catch(e:Exception){try{ctx.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))}catch(e2:Exception){}}}.padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){Text(row.first,color=fg,fontSize=16.sp);Text(row.second,color=muted,fontSize=12.sp)}
        Text(if(row.third)"\u2713" else "\u2717",color=if(row.third)Color(0xFF22C55E) else Color(0xFFEF4444),fontSize=20.sp,fontWeight=FontWeight.Bold)}
       if(idx<rows.lastIndex)HorizontalDivider(color=Color(0xFF32205C))}}
     Text("Tap a row to grant it. Eyes and Default assistant must be flipped by you on the phone page, Android does not let her do it herself.",color=muted,fontSize=12.sp,modifier=Modifier.padding(top=6.dp))}
    Spacer(Modifier.height(22.dp)); Text("T E X T   S I Z E",color=muted,fontSize=12.sp); Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(panel).padding(12.dp),verticalAlignment=Alignment.CenterVertically){
     Box(Modifier.size(46.dp).clip(CircleShape).background(Panel2).clickable{if(textSize>13f)textSize-=1f},contentAlignment=Alignment.Center){Text("A-",color=Cream,fontWeight=FontWeight.Bold)}
     Text("  ${textSize.toInt()}  ",color=fg,fontSize=18.sp,modifier=Modifier.weight(1f))
     Box(Modifier.size(46.dp).clip(CircleShape).background(Gold).clickable{if(textSize<24f)textSize+=1f},contentAlignment=Alignment.Center){Text("A+",color=Color(0xFF1B0F33),fontWeight=FontWeight.Bold)}}
    Spacer(Modifier.height(8.dp)); Text("Preview text at this size.",color=fg,fontSize=textSize.sp)
    Spacer(Modifier.height(22.dp)); Text("Z E N N I   V O I C E",color=muted,fontSize=12.sp); Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(panel).padding(16.dp),verticalAlignment=Alignment.CenterVertically){
     Column(Modifier.weight(1f)){Text("Speak replies",color=fg,fontSize=17.sp)
      Text("Free phone voice, tuned soft and feminine. Say speak that anytime.",color=muted,lineHeight=20.sp)}
     Switch(checked=voiceOn,onCheckedChange={voiceOn=it;keyPrefs.edit().putBoolean("voiceOn",it).apply();if(it)ZenniVoice.speak("Hello Administrator. This is my voice. I am here.") else ZenniVoice.stop()})}
    Spacer(Modifier.height(22.dp)); Text("Z E N N I   C L O C K",color=muted,fontSize=12.sp); Spacer(Modifier.height(8.dp))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(panel).padding(16.dp)){
     Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brush.horizontalGradient(listOf(Color(0xFF170C2E),Color(0xFF3A2270),Color(0xFF170C2E)))).border(1.dp,Gold,RoundedCornerShape(20.dp)).padding(vertical=18.dp),contentAlignment=Alignment.Center){
      Column(horizontalAlignment=Alignment.CenterHorizontally){
       Text(clockLabelSec(nowMs),color=Color(0xFFF5EFFF),fontSize=38.sp,fontWeight=FontWeight.Bold,fontFamily=FontFamily.Serif,letterSpacing=2.sp)
       Spacer(Modifier.height(4.dp))
       Box(Modifier.width(54.dp).height(2.dp).clip(RoundedCornerShape(2.dp)).background(Gold))
       Spacer(Modifier.height(6.dp))
       Text(dateLabel(Calendar.getInstance().apply{timeInMillis=nowMs}),color=Color(0xFFC9BBE6),fontSize=15.sp,letterSpacing=1.sp)}}
     Text("I greet you by notification at 7:00 AM, 12:00 PM and 6:00 PM. Those greetings never enter your chats.",color=muted,lineHeight=21.sp,modifier=Modifier.padding(top=6.dp))
     Text("Say: remind me to drink water at 4pm, or remind me to rest in 20 minutes.",color=accent,lineHeight=21.sp,modifier=Modifier.padding(top=8.dp))
     if(reminders.isEmpty())Text("No reminders set.",color=muted,modifier=Modifier.padding(top=10.dp))
     reminders.forEach{r->Row(Modifier.fillMaxWidth().padding(top=10.dp),verticalAlignment=Alignment.CenterVertically){
      Text("${clockLabel(r.at)}  ${r.text}",color=fg,modifier=Modifier.weight(1f))
      LineIcon("x",muted,Modifier.size(18.dp).clickable{cancelZenniAlarm(ctx,((r.at/1000)%2000000000).toInt());reminders.remove(r);saveReminders(ctx,reminders)})}}}
    Spacer(Modifier.height(22.dp)); Text("A P I   K E Y S",color=muted,fontSize=12.sp); Spacer(Modifier.height(8.dp))
     Text("Key 1 \u00b7 Groq (main)",color=accent,fontSize=14.sp); Spacer(Modifier.height(6.dp))
     Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(panel).padding(16.dp)){BasicTextField(groqKey,{groqKey=it;test1=0;testMsg1=""},Modifier.fillMaxWidth(),visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),textStyle=TextStyle(color=fg,fontSize=16.sp),decorationBox={if(groqKey.isEmpty())Text("Paste Groq key",color=muted);it()})};Box(Modifier.width(10.dp));Box(Modifier.size(52.dp).clip(CircleShape).background(if(test1==2)Color(0xFF1E7A46) else if(test1==3)Color(0xFF8C2B2B) else Panel2).clickable{if(test1!=1){test1=1;testMsg1="";scope.launch{val r=testBrain("https://api.groq.com/openai/v1/chat/completions","openai/gpt-oss-120b",groqKey);if(r=="OK"){test1=2;testMsg1="Connected"}else{test1=3;testMsg1=r}}}},contentAlignment=Alignment.Center){Text(if(test1==2)"\u2713" else if(test1==3)"\u2715" else if(test1==1)"\u2026" else "Test",color=Cream,fontSize=if(test1==0)13.sp else 20.sp,fontWeight=FontWeight.Bold)}}
     if(testMsg1.isNotEmpty())Text(testMsg1,color=if(test1==2)Color(0xFF4ADE80) else Color(0xFFF87171),fontSize=13.sp,modifier=Modifier.padding(top=6.dp))
     Spacer(Modifier.height(14.dp)); Text("Key 2 \u00b7 OpenRouter (backup)",color=accent,fontSize=14.sp); Spacer(Modifier.height(6.dp))
     Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(panel).padding(16.dp)){BasicTextField(openRouterKey,{openRouterKey=it;test2=0;testMsg2=""},Modifier.fillMaxWidth(),visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),textStyle=TextStyle(color=fg,fontSize=16.sp),decorationBox={if(openRouterKey.isEmpty())Text("Paste OpenRouter key",color=muted);it()})};Box(Modifier.width(10.dp));Box(Modifier.size(52.dp).clip(CircleShape).background(if(test2==2)Color(0xFF1E7A46) else if(test2==3)Color(0xFF8C2B2B) else Panel2).clickable{if(test2!=1){test2=1;testMsg2="";scope.launch{val r=testBrain("https://openrouter.ai/api/v1/chat/completions","openrouter/free",openRouterKey);if(r=="OK"){test2=2;testMsg2="Connected"}else{test2=3;testMsg2=r}}}},contentAlignment=Alignment.Center){Text(if(test2==2)"\u2713" else if(test2==3)"\u2715" else if(test2==1)"\u2026" else "Test",color=Cream,fontSize=if(test2==0)13.sp else 20.sp,fontWeight=FontWeight.Bold)}}
     if(testMsg2.isNotEmpty())Text(testMsg2,color=if(test2==2)Color(0xFF4ADE80) else Color(0xFFF87171),fontSize=13.sp,modifier=Modifier.padding(top=6.dp))
     Spacer(Modifier.height(14.dp)); Text("Key 3 \u00b7 Cloudflare token",color=accent,fontSize=14.sp); Spacer(Modifier.height(6.dp))
     Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(panel).padding(16.dp)){BasicTextField(cloudflareToken,{cloudflareToken=it;test3=0;testMsg3=""},Modifier.fillMaxWidth(),visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),textStyle=TextStyle(color=fg,fontSize=16.sp),decorationBox={if(cloudflareToken.isEmpty())Text("Paste Cloudflare token",color=muted);it()})};Box(Modifier.width(10.dp));Box(Modifier.size(52.dp).clip(CircleShape).background(if(test3==2)Color(0xFF1E7A46) else if(test3==3)Color(0xFF8C2B2B) else Panel2).clickable{if(test3!=1){test3=1;testMsg3="";scope.launch{val r=testBrain("https://api.cloudflare.com/client/v4/accounts/48d3dbd9171bc63ab98f109b307c8dc0/ai/v1/chat/completions","@cf/meta/llama-3.3-70b-instruct-fp8-fast",cloudflareToken);if(r=="OK"){test3=2;testMsg3="Connected"}else{test3=3;testMsg3=r}}}},contentAlignment=Alignment.Center){Text(if(test3==2)"\u2713" else if(test3==3)"\u2715" else if(test3==1)"\u2026" else "Test",color=Cream,fontSize=if(test3==0)13.sp else 20.sp,fontWeight=FontWeight.Bold)}}
     if(testMsg3.isNotEmpty())Text(testMsg3,color=if(test3==2)Color(0xFF4ADE80) else Color(0xFFF87171),fontSize=13.sp,modifier=Modifier.padding(top=6.dp))
     Spacer(Modifier.height(14.dp)); Text("Key 4 \u00b7 Gemini key",color=accent,fontSize=14.sp); Spacer(Modifier.height(6.dp))
     Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(panel).padding(16.dp)){BasicTextField(geminiKey,{geminiKey=it;test4=0;testMsg4=""},Modifier.fillMaxWidth(),visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),textStyle=TextStyle(color=fg,fontSize=16.sp),decorationBox={if(geminiKey.isEmpty())Text("Paste Gemini key",color=muted);it()})};Box(Modifier.width(10.dp));Box(Modifier.size(52.dp).clip(CircleShape).background(if(test4==2)Color(0xFF1E7A46) else if(test4==3)Color(0xFF8C2B2B) else Panel2).clickable{if(test4!=1){test4=1;testMsg4="";scope.launch{val r=testBrain("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions","gemini-3.5-flash-lite",geminiKey);if(r=="OK"){test4=2;testMsg4="Connected"}else{test4=3;testMsg4=r}}}},contentAlignment=Alignment.Center){Text(if(test4==2)"\u2713" else if(test4==3)"\u2715" else if(test4==1)"\u2026" else "Test",color=Cream,fontSize=if(test4==0)13.sp else 20.sp,fontWeight=FontWeight.Bold)}}
     if(testMsg4.isNotEmpty())Text(testMsg4,color=if(test4==2)Color(0xFF4ADE80) else Color(0xFFF87171),fontSize=13.sp,modifier=Modifier.padding(top=6.dp))
      Spacer(Modifier.height(14.dp)); Text("Key 5 \u00b7 Tavily search key (my eyes on the web)",color=accent,fontSize=14.sp); Spacer(Modifier.height(6.dp))
      Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(panel).padding(16.dp)){BasicTextField(tavilyKey,{tavilyKey=it;test5=0;testMsg5=""},Modifier.fillMaxWidth(),visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),textStyle=TextStyle(color=fg,fontSize=16.sp),decorationBox={if(tavilyKey.isEmpty())Text("Paste Tavily key, starts with tvly-",color=muted);it()})};Box(Modifier.width(10.dp));Box(Modifier.size(52.dp).clip(CircleShape).background(if(test5==2)Color(0xFF1E7A46) else if(test5==3)Color(0xFF8C2B2B) else Panel2).clickable{if(test5!=1){test5=1;testMsg5="";scope.launch{val r=tavilySearch("latest Android version",tavilyKey);if(r.isNotBlank()){test5=2;testMsg5="Search works. I can see the live web now."}else{test5=3;testMsg5="Search did not answer. Check the key and your data."}}}}){Text(if(test5==1)"..." else "Test",color=Cream,modifier=Modifier.align(Alignment.Center))}}
      if(testMsg5.isNotEmpty())Text(testMsg5,color=if(test5==2)Color(0xFF4ADE80) else Color(0xFFF87171),fontSize=13.sp,modifier=Modifier.padding(top=6.dp))
     Spacer(Modifier.height(14.dp)); Text("Normal chat uses one key, switching silently if it fails. Every image and deep search: I brief all working keys, compare their answers, and write my own final answer.",color=muted,lineHeight=21.sp)
     Spacer(Modifier.height(22.dp))
    Row{Text("U S A G E",color=muted,fontSize=12.sp);Spacer(Modifier.weight(1f));Text("Used: 0 / Left: --",color=fg)}
    Spacer(Modifier.height(18.dp))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(panel).clickable{dark=!dark}.padding(16.dp)){
     Text("A P P E A R A N C E",color=muted,fontSize=12.sp);Spacer(Modifier.weight(1f));Text(if(dark)"Dark" else "Soft light",color=accent)}
    Spacer(Modifier.height(20.dp))
    Text("The API is only for Deep answers. Everything else is answered locally, on your device.",color=muted,lineHeight=22.sp)
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment=Alignment.CenterVertically){LoadingCat(52.dp);Spacer(Modifier.width(12.dp));Text("L O A D I N G",color=muted,fontSize=12.sp)}
    Spacer(Modifier.height(16.dp))
    Text("Chats, settings and the API keys above are saved on this phone.",color=muted,lineHeight=22.sp)
    Spacer(Modifier.height(28.dp))
   }
  }
 }
}

@Composable fun ChatRow(c:Chat,active:Boolean,fg:Color,onClick:()->Unit,onArchive:()->Unit,onDelete:()->Unit){
 var menu by remember{mutableStateOf(false)}; var rename by remember{mutableStateOf(false)}
 Box{
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
   .background(if(active)Color(0xFF2E1D57) else Color.Transparent)
   .then(if(active)Modifier.border(1.dp,Color(0xFF6D4FC2),RoundedCornerShape(16.dp)) else Modifier)
   .pointerInput(c.id){detectTapGestures(onTap={onClick()},onLongPress={menu=true})}
   .padding(14.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){
      Text(c.title,color=if(active)GoldLight else fg,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
    Text(run{val d=(System.currentTimeMillis()-c.createdAt)/60000;when{d<1L->"Now";d<60L->"${d}m";d<1440L->"${d/60}h";else->"${d/1440}d"}},color=Muted,fontSize=12.sp);Text("  •••",color=Muted,modifier=Modifier.clickable{menu=true})
     if(c.pinned){Spacer(Modifier.width(8.dp));Image(painterResource(R.drawable.zenni_pin),contentDescription="Pinned",modifier=Modifier.size(20.dp))}}
   val last=c.msgs.lastOrNull{it.pastedWords==0}?.text?:"No messages yet"
   Text(last.replace("\n"," "),color=Muted,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.fillMaxWidth().padding(top=4.dp))
  }
   DropdownMenu(expanded=menu,onDismissRequest={menu=false},
    modifier=Modifier.width(212.dp).background(Color(0xFF3B2373)).border(1.dp,Color(0xFF6D4FC2),RoundedCornerShape(18.dp)),
    shape=RoundedCornerShape(18.dp),containerColor=Color(0xFF3B2373)){
    DropdownMenuItem(text={Text("Rename",color=Cream,fontSize=15.sp)},
     leadingIcon={LineIcon("newchat",GoldLight,Modifier.size(20.dp))},
     onClick={menu=false;rename=true},contentPadding=PaddingValues(horizontal=14.dp,vertical=2.dp),modifier=Modifier.height(44.dp))
    DropdownMenuItem(text={Text(if(c.pinned)"Unpin" else "Pin",color=Cream,fontSize=15.sp)},
     leadingIcon={Image(painterResource(R.drawable.zenni_pin),contentDescription=null,modifier=Modifier.size(22.dp))},
     onClick={c.pinned=!c.pinned;menu=false},contentPadding=PaddingValues(horizontal=14.dp,vertical=2.dp),modifier=Modifier.height(44.dp))
    DropdownMenuItem(text={Text(if(c.archived)"Unarchive" else "Archive",color=Cream,fontSize=15.sp)},
     leadingIcon={Image(painterResource(R.drawable.zenni_archive),contentDescription=null,modifier=Modifier.size(22.dp))},
     onClick={menu=false;c.archived=!c.archived;if(c.archived)onArchive()},contentPadding=PaddingValues(horizontal=14.dp,vertical=2.dp),modifier=Modifier.height(44.dp))
    DropdownMenuItem(text={Text("Delete",color=Color(0xFFFF7A6B),fontSize=15.sp)},
     leadingIcon={Image(painterResource(R.drawable.zenni_delete),contentDescription=null,modifier=Modifier.size(22.dp))},
     onClick={menu=false;onDelete()},contentPadding=PaddingValues(horizontal=14.dp,vertical=2.dp),modifier=Modifier.height(44.dp))
   }
 }
 if(rename){
  var name by remember{mutableStateOf(c.title)}
  AlertDialog(onDismissRequest={rename=false},containerColor=Color(0xFF2E1D57),titleContentColor=Cream,textContentColor=Cream,title={Text("Rename chat")},
   text={OutlinedTextField(name,{name=it},singleLine=true,colors=OutlinedTextFieldDefaults.colors(focusedTextColor=Cream,unfocusedTextColor=Cream,cursorColor=GoldLight,focusedBorderColor=GoldLight,unfocusedBorderColor=Muted))},
   confirmButton={TextButton({if(name.isNotBlank())c.title=name;rename=false}){Text("Save")}},
   dismissButton={TextButton({rename=false}){Text("Cancel")}})
 }
}

// ===== Zenni side icon + glass water orb (build 581) =====
class ZenniOrbView(ctx:Context):android.view.View(ctx){
 var amp=0.12f; var ampTarget=0.12f; var phase=0f; var glow=0f; var iconMode=true; var revealed=false
 private val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
 private val path=android.graphics.Path()
 private var catBmp:android.graphics.Bitmap?=null
 init{try{val id=resources.getIdentifier("zenni_cat","drawable",ctx.packageName);if(id!=0){val d=androidx.core.content.ContextCompat.getDrawable(ctx,id);if(d!=null){catBmp=android.graphics.Bitmap.createBitmap(160,160,android.graphics.Bitmap.Config.ARGB_8888);val c=android.graphics.Canvas(catBmp!!);d.setBounds(0,0,160,160);d.draw(c)}}}catch(e:Exception){}}
 override fun onDraw(c:android.graphics.Canvas){
  val w=width.toFloat();val h=height.toFloat();val cx=w/2f;val cy=h/2f;val r=min(w,h)/2f-2f
  if(r<=4f)return
  // green hold glow filling from bottom
  if(glow>0f){p.style=android.graphics.Paint.Style.FILL;p.shader=null;p.color=android.graphics.Color.argb((90+140*glow).toInt(),34,197,94)
   path.reset();path.addCircle(cx,cy,r,android.graphics.Path.Direction.CW);c.save();c.clipPath(path)
   c.drawRect(0f,h*(1f-glow),w,h,p);c.restore()}
  // glass body: violet radial gradient, light from top-left
  p.style=android.graphics.Paint.Style.FILL
  p.shader=android.graphics.RadialGradient(cx-r*0.35f,cy-r*0.4f,r*1.9f,
   intArrayOf(android.graphics.Color.argb(235,139,92,246),android.graphics.Color.argb(235,76,29,149),android.graphics.Color.argb(240,24,10,48)),
   floatArrayOf(0f,0.55f,1f),android.graphics.Shader.TileMode.CLAMP)
  c.drawCircle(cx,cy,r,p);p.shader=null
  // water waves inside, clipped to circle
  c.save();path.reset();path.addCircle(cx,cy,r,android.graphics.Path.Direction.CW);c.clipPath(path)
  for(layer in 0..2){
   val baseY=cy+r*(0.08f+layer*0.16f)
   val a=r*(0.03f+amp*0.16f)*(1f-layer*0.22f)
   val len=r*(1.5f-layer*0.28f)
   p.color=when(layer){0->android.graphics.Color.argb(165,96,190,255);1->android.graphics.Color.argb(175,38,130,240);else->android.graphics.Color.argb(195,16,84,200)}
   path.reset();path.moveTo(cx-r,baseY)
   var x=cx-r
   while(x<=cx+r){val t=(x-(cx-r))/(2f*r)
    val y=baseY+sin((x/len)*6.283f+phase*(1f+layer*0.35f)).toFloat()*a
      +sin((x/(len*0.45f))*6.283f-phase*1.7f+layer).toFloat()*a*0.45f
    path.lineTo(x,y);x+=r/28f}
   path.lineTo(cx+r,cy+r);path.lineTo(cx-r,cy+r);path.close();c.drawPath(path,p)}
  // mist and fog drifting inside the glass
  for(m in 0..4){
   val mx=cx+sin(phase*0.35f+m*1.7f).toFloat()*r*0.45f
   val my=cy-r*0.35f+m*r*0.17f+cos(phase*0.5f+m*2.3f).toFloat()*r*0.05f
   val mr=r*(0.42f+m*0.07f)
   p.shader=android.graphics.RadialGradient(mx,my,mr,
    intArrayOf(android.graphics.Color.argb(52,225,242,255),android.graphics.Color.argb(0,225,242,255)),
    floatArrayOf(0f,1f),android.graphics.Shader.TileMode.CLAMP)
   c.drawCircle(mx,my,mr,p)}
  p.shader=null
  // pale foam line riding the top wave
  p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=max(1f,r*0.018f)
  p.color=android.graphics.Color.argb(150,220,242,255);path.reset()
  var fx=cx-r;val fBase=cy+r*0.08f;val fA=r*(0.03f+amp*0.16f)
  while(fx<=cx+r){val fy=fBase+sin((fx/(r*1.5f))*6.283f+phase).toFloat()*fA+sin((fx/(r*0.675f))*6.283f-phase*1.7f).toFloat()*fA*0.45f
   if(fx==cx-r)path.moveTo(fx,fy) else path.lineTo(fx,fy);fx+=r/28f}
  c.drawPath(path,p);p.style=android.graphics.Paint.Style.FILL
  // cat icon cropped inside while in icon mode
  if(iconMode&&revealed&&catBmp!=null){p.alpha=235
   val s2=r*1.7f;c.drawBitmap(catBmp!!,null,android.graphics.RectF(cx-s2/2f,cy-s2/2f,cx+s2/2f,cy+s2/2f),p);p.alpha=255}
  // reflective glass highlight
  p.shader=android.graphics.RadialGradient(cx-r*0.38f,cy-r*0.45f,r*0.85f,
   intArrayOf(android.graphics.Color.argb(150,255,255,255),android.graphics.Color.argb(0,255,255,255)),
   floatArrayOf(0f,1f),android.graphics.Shader.TileMode.CLAMP)
  c.drawCircle(cx,cy,r,p);p.shader=null
  // bright rim + small specular dot
  p.style=android.graphics.Paint.Style.STROKE;p.strokeWidth=max(1.2f,r*0.022f)
  p.color=android.graphics.Color.argb(170,221,214,254);c.drawCircle(cx,cy,r-p.strokeWidth/2f,p)
  p.style=android.graphics.Paint.Style.FILL;p.color=android.graphics.Color.argb(200,255,255,255)
  c.drawCircle(cx-r*0.42f,cy-r*0.52f,r*0.07f,p)
  c.restore()
 }
}

fun zenniRecognizer(ctx:Context):SpeechRecognizer{
 // Ask Google's ear directly. If Zenni is default assistant, the default
 // recognizer is Zenni's own stub, which hears nothing.
 val candidates=listOf(
  android.content.ComponentName("com.google.android.googlequicksearchbox",
   "com.google.android.voicesearch.serviceapi.GoogleRecognitionService"),
  android.content.ComponentName("com.google.android.tts",
   "com.google.android.tts.service.GoogleTTSRecognitionService"))
 for(c in candidates){
  try{ctx.packageManager.getServiceInfo(c,0)
   return SpeechRecognizer.createSpeechRecognizer(ctx,c)}catch(e:Exception){}}
 return zenniRecognizer(ctx)}

class ZenniOrbService:android.app.Service(){
 private lateinit var wm:android.view.WindowManager
 private lateinit var orb:ZenniOrbView
 private lateinit var caption:android.widget.TextView
 private lateinit var box:android.widget.LinearLayout
 private lateinit var lp:android.view.WindowManager.LayoutParams
 private val handler=android.os.Handler(android.os.Looper.getMainLooper())
 private var stage=0 //0 tucked 1 clear 2 revealed 3 deploying 4 active
 private var orbTarget=0f;private var orbNow=0f;private var curX=0f;private var curY=0f;private var curW=0f;private var curH=0f;private var tx=0f;private var ty=0f;private var tw=0f;private var th=0f;private var tAlpha=0f
 private var holding=false;private var holdStart=0L;private var lastFrame=0L;private var arrive:((()->Unit)?)=null
 private var recognizer:SpeechRecognizer?=null;private var sessionText="";private var sessionActive=false;private var imeBottom=0;private var lastImeCheck=0L
 private var pendingRun:Runnable?=null
 private var typingMode=false;private var endAfter=false;private var stopSwallow=false;private var operateMode=false
 private fun opCmd(cmd:String,extra:(Intent)->Unit={}){
  try{sendBroadcast(Intent("com.administrator.zenni.CMD").setPackage(packageName)
   .putExtra("cmd",cmd).also(extra))}catch(e:Exception){}}
 private fun confirmResume(words:String="Done."){
  caption.text=words;speakBack(words,!endAfter)}
 private var panel:android.widget.ScrollView?=null;private var panelText:android.widget.TextView?=null
 private var panelImgs:android.widget.GridLayout?=null;private var edgeView:EdgePulseView?=null
 private fun spotDir():java.io.File{val d=java.io.File(cacheDir,"zenni_spot");if(!d.exists())d.mkdirs()
  val cut=System.currentTimeMillis()-24*3600*1000L
  try{d.listFiles()?.forEach{if(it.lastModified()<cut)it.delete()}}catch(e:Exception){}
  return d}
 private fun spotBitmap(url:String):android.graphics.Bitmap?{
  val f=java.io.File(spotDir(),url.hashCode().toString()+".img")
  if(f.exists()&&System.currentTimeMillis()-f.lastModified()<24*3600*1000L)
   return try{android.graphics.BitmapFactory.decodeFile(f.absolutePath)}catch(e:Exception){null}
  return try{val c=java.net.URL(url).openConnection() as java.net.HttpURLConnection
   c.connectTimeout=12000;c.readTimeout=20000;c.setRequestProperty("User-Agent","Mozilla/5.0")
   val bytes=c.inputStream.readBytes();f.writeBytes(bytes)
   android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size)}catch(e:Exception){null}}
 private fun showResults(text:String,urls:List<String>){
  try{
   if(panel==null){
    val inner=android.widget.LinearLayout(this);inner.orientation=android.widget.LinearLayout.VERTICAL
    inner.setPadding(dp(14f).toInt(),dp(12f).toInt(),dp(14f).toInt(),dp(12f).toInt())
    panelText=android.widget.TextView(this);panelText!!.setTextColor(android.graphics.Color.WHITE);panelText!!.textSize=13.5f
    panelImgs=android.widget.GridLayout(this);panelImgs!!.columnCount=6
    inner.addView(panelText);inner.addView(panelImgs)
    panel=android.widget.ScrollView(this);panel!!.addView(inner)
    panel!!.background=android.graphics.drawable.GradientDrawable().apply{cornerRadius=dp(20f);setColor(android.graphics.Color.argb(232,20,10,42))}
    val plp=android.view.WindowManager.LayoutParams((resources.displayMetrics.widthPixels*0.8f).toInt(),dp(300f).toInt(),
     if(Build.VERSION.SDK_INT>=26)android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else 2038,
     android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,android.graphics.PixelFormat.TRANSLUCENT)
    plp.gravity=android.view.Gravity.TOP or android.view.Gravity.START
    plp.x=dp(10f).toInt();plp.y=dp(140f).toInt()
    wm.addView(panel,plp)}
   panel!!.visibility=android.view.View.VISIBLE;panel!!.scrollTo(0,0)
   panelText!!.text=text
   panelImgs!!.removeAllViews()
   val cell=((resources.displayMetrics.widthPixels*0.8f-dp(40f))/6).toInt()
   val slots=urls.take(6).map{val iv=android.widget.ImageView(this)
    iv.layoutParams=android.widget.GridLayout.LayoutParams().apply{width=cell;height=cell;setMargins(3,3,3,3)}
    iv.scaleType=android.widget.ImageView.ScaleType.CENTER_CROP
    iv.setBackgroundColor(android.graphics.Color.argb(90,90,60,160))
    panelImgs!!.addView(iv);iv}
   Thread{urls.take(6).forEachIndexed{i,u->val b=spotBitmap(u)
    if(b!=null)handler.post{try{slots[i].setImageBitmap(b)}catch(e:Exception){}}}}.start()
  }catch(e:Exception){}}
 private fun hidePanel(){try{panel?.visibility=android.view.View.GONE}catch(e:Exception){}}
 private fun edgePulse(){
  try{edgeView?.let{wm.removeView(it)}
   val ev=EdgePulseView(this);edgeView=ev
   val elp=android.view.WindowManager.LayoutParams(-1,-1,
    if(Build.VERSION.SDK_INT>=26)android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else 2038,
    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
    android.graphics.PixelFormat.TRANSLUCENT)
   wm.addView(ev,elp)
   handler.postDelayed({try{wm.removeView(ev)}catch(e:Exception){};if(edgeView===ev)edgeView=null},2400)
  }catch(e:Exception){}}
 private fun cancelPending(){pendingRun?.let{handler.removeCallbacks(it)};pendingRun=null}
 private fun schedulePending(delay:Long,full:String){cancelPending();val r=Runnable{pendingRun=null;if(sessionActive){sessionActive=false;sessionText="";try{recognizer?.cancel()}catch(e:Exception){};caption.text=if(full.isEmpty())"Bye, Administrator." else "On it.";if(full.isEmpty())speakBack("Bye, Administrator.") else answer(full)}};pendingRun=r;handler.postDelayed(r,delay)}
 private fun dp(v:Float)=(v*resources.displayMetrics.density)
 override fun onBind(i:Intent?)=null
 override fun onStartCommand(i:Intent?,f:Int,id:Int):Int{
  if(i?.action=="com.administrator.zenni.DEPLOY")handler.postDelayed({if(stage<=2){stage=2;deploy()}},250)
  return android.app.Service.START_STICKY}
 override fun onCreate(){super.onCreate()
  try{val nm=getSystemService(NotificationManager::class.java)
   nm.createNotificationChannel(NotificationChannel("zenni_orb","Zenni side icon",NotificationManager.IMPORTANCE_MIN))
   val n=android.app.Notification.Builder(this,"zenni_orb").setContentTitle("Zenni").setContentText("Side icon ready. Long-press her to talk.")
    .setSmallIcon(resources.getIdentifier("zenni_cat","drawable",packageName).let{if(it==0)android.R.drawable.ic_dialog_info else it}).build()
   if(Build.VERSION.SDK_INT>=34)startForeground(77,n,128) else startForeground(77,n)}catch(e:Exception){}
  if(!android.provider.Settings.canDrawOverlays(this)){stopSelf();return}
  wm=getSystemService(android.view.WindowManager::class.java)
  orb=ZenniOrbView(this);caption=android.widget.TextView(this)
  caption.setTextColor(android.graphics.Color.WHITE);caption.textSize=14f;caption.maxWidth=dp(235f).toInt()
  caption.setPadding(dp(10f).toInt(),dp(7f).toInt(),dp(10f).toInt(),dp(7f).toInt())
  caption.background=android.graphics.drawable.GradientDrawable().apply{cornerRadius=dp(16f);setColor(android.graphics.Color.argb(205,24,12,48))}
  caption.visibility=android.view.View.GONE
  box=android.widget.LinearLayout(this);box.orientation=android.widget.LinearLayout.HORIZONTAL
  box.gravity=android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.END;box.addView(orb);box.addView(caption)
  val size=dp(54f).toInt();val zone=dp(140f).toInt()
  orb.layoutParams=android.widget.LinearLayout.LayoutParams(size,size)
  lp=android.view.WindowManager.LayoutParams(zone,zone,
   if(Build.VERSION.SDK_INT>=26)android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else 2038,
   android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
   android.graphics.PixelFormat.TRANSLUCENT)
  lp.gravity=android.view.Gravity.TOP or android.view.Gravity.START
  val sh=resources.displayMetrics.heightPixels
  lp.x=(resources.displayMetrics.widthPixels-dp(114f)).toInt();lp.y=(sh*0.80f-dp(43f)).toInt();lp.alpha=0f
  tx=lp.x.toFloat();ty=lp.y.toFloat();tw=zone.toFloat();th=zone.toFloat();orbTarget=size.toFloat();orbNow=size.toFloat();curX=tx;curY=ty;curW=tw;curH=th
  try{wm.addView(box,lp)}catch(e:Exception){stopSelf();return}
  box.setOnTouchListener{v,e->onTouch(e);true}
  box.setOnApplyWindowInsetsListener{v,ins->try{imeBottom=if(Build.VERSION.SDK_INT>=30)ins.getInsets(android.view.WindowInsets.Type.ime()).bottom else 0}catch(e:Exception){};ins}
  frameLoop()
  // invisible bottom-corner gesture strips: diagonal swipe up-inward wakes her
  for(side in 0..1){
   val gv=android.view.View(this)
   val glp=android.view.WindowManager.LayoutParams(dp(84f).toInt(),dp(44f).toInt(),
    if(Build.VERSION.SDK_INT>=26)android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else 2038,
    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
    android.graphics.PixelFormat.TRANSLUCENT)
   glp.gravity=android.view.Gravity.BOTTOM or if(side==0)android.view.Gravity.START else android.view.Gravity.END
   var downX=0f;var downY=0f;var downT=0L;var fired=false
   gv.setOnTouchListener{v,e->
    when(e.action){
     android.view.MotionEvent.ACTION_DOWN->{downX=e.rawX;downY=e.rawY;downT=System.currentTimeMillis();fired=false}
     android.view.MotionEvent.ACTION_MOVE->{
      val dx=e.rawX-downX;val dy=e.rawY-downY;val dt=System.currentTimeMillis()-downT
      val inward=if(side==0)dx>dp(36f) else dx<-dp(36f)
      if(!fired&&stage<=2&&dy<-dp(64f)&&inward&&dt in 120..900){fired=true;wakeFromGesture()}}}
    true}
   try{wm.addView(gv,glp)}catch(e:Exception){}}
 }
 private fun wakeFromGesture(){
  stage=2;orb.iconMode=true;orb.revealed=true
  try{val vib=getSystemService(android.os.Vibrator::class.java);vib?.vibrate(android.os.VibrationEffect.createOneShot(35,110))}catch(e:Exception){}
  val sh=resources.displayMetrics.heightPixels.toFloat()
  orbTarget=dp(58f)
  setTarget(resources.displayMetrics.widthPixels-dp(131f),sh*0.80f-dp(43f),dp(140f),dp(140f),1f)
  handler.postDelayed({if(stage==2){stage=0;orb.revealed=false
   setTarget(resources.displayMetrics.widthPixels-dp(114f),sh*0.80f-dp(43f),dp(140f),dp(140f),0f)}},9000)}
 private fun setTarget(x:Float,y:Float,w:Float,h:Float,alpha:Float,after:((()->Unit)?)=null){
  tx=x;ty=y;tw=w;th=h;tAlpha=alpha;arrive=after}
 private fun frameLoop(){
  android.view.Choreographer.getInstance().postFrameCallback{now->
   val dt=if(lastFrame==0L)0.016f else ((now-lastFrame)/1e9f).coerceIn(0.001f,0.05f);lastFrame=now
   // critically-damped style easing: frame-rate independent, no jumps
   val k=1f-exp(-dt*7.5f)
   if(now-lastImeCheck>250_000_000L){lastImeCheck=now
    try{val ins=box.rootWindowInsets;if(ins!=null)imeBottom=if(Build.VERSION.SDK_INT>=30)ins.getInsets(android.view.WindowInsets.Type.ime()).bottom else 0}catch(e:Exception){}
    if(stage<=2){val sh2=resources.displayMetrics.heightPixels.toFloat()
     ty=if(imeBottom>dp(180f))sh2-imeBottom-dp(146f) else sh2*0.80f-dp(43f)}}
   curX+=(tx-curX)*k;curY+=(ty-curY)*k;curW+=(tw-curW)*k;curH+=(th-curH)*k
   if(abs(tx-curX)<2f)curX=tx;if(abs(ty-curY)<2f)curY=ty;if(abs(tw-curW)<2f)curW=tw;if(abs(th-curH)<2f)curH=th
   lp.x=curX.toInt();lp.y=curY.toInt();lp.width=curW.toInt().coerceAtLeast(8);lp.height=curH.toInt().coerceAtLeast(8)
   orbNow+=(orbTarget-orbNow)*k;if(abs(orbTarget-orbNow)<1.5f)orbNow=orbTarget
   lp.alpha+=(tAlpha-lp.alpha)*(1f-exp(-dt*5f))
   if(curX==tx&&curY==ty&&curW==tw){val a=arrive;arrive=null;a?.invoke()}
   // hold glow over exactly 3 seconds
   if(holding){orb.glow=((System.currentTimeMillis()-holdStart)/3000f).coerceIn(0f,1f)
    if(orb.glow>=1f){holding=false;orb.glow=0f;deploy()}}
   else if(orb.glow>0f)orb.glow=(orb.glow-dt*2.2f).coerceAtLeast(0f)
   // waves: amplitude eases, phase flows faster when loud
   orb.amp+=(orb.ampTarget-orb.amp)*(1f-exp(-dt*9f))
   orb.phase+=dt*(1.6f+orb.amp*5.5f)
   orb.layoutParams=android.widget.LinearLayout.LayoutParams(orbNow.toInt().coerceAtLeast(8),orbNow.toInt().coerceAtLeast(8))
   try{wm.updateViewLayout(box,lp)}catch(e:Exception){}
   orb.invalidate();frameLoop()}}
 private fun idleFade(){handler.postDelayed({if(stage==0)tAlpha=0f},3000)}
 private fun onTouch(e:android.view.MotionEvent){
  when(e.action){
   android.view.MotionEvent.ACTION_DOWN->{
    if(stage>=3){cancelPending();sessionActive=false;try{recognizer?.cancel()}catch(ex:Exception){};arrive=null;retreat()}
    else if(stage==0){stage=1;tAlpha=0.95f;idleFade()}
    else if(stage==1){stage=2;orb.revealed=true;tAlpha=1f
     orbTarget=dp(58f);setTarget(resources.displayMetrics.widthPixels-dp(131f),lp.y.toFloat(),dp(140f),dp(140f),1f)}
    else if(stage==2){holding=true;holdStart=System.currentTimeMillis()}}
   android.view.MotionEvent.ACTION_UP,android.view.MotionEvent.ACTION_CANCEL->{
    if(holding){holding=false}
    if(stage==2&&!holding)handler.postDelayed({if(stage==2){stage=0;orb.revealed=false
     orbTarget=dp(54f);setTarget(resources.displayMetrics.widthPixels-dp(114f),lp.y.toFloat(),dp(140f),dp(140f),0f)}},6000)}}}
 private fun deploy(){if(stage>=3)return;stage=3;edgePulse();hidePanel();orb.iconMode=false;orb.revealed=false
  try{val vib=getSystemService(android.os.Vibrator::class.java);vib?.vibrate(android.os.VibrationEffect.createOneShot(45,120))}catch(e:Exception){}
  val sw=resources.displayMetrics.widthPixels.toFloat();val sh=resources.displayMetrics.heightPixels.toFloat()
  val big=dp(228f)
  // start tiny at centre like far away, grow to middle size only
  curX=sw/2-dp(14f);curY=sh/2-dp(14f);curW=dp(28f);curH=dp(28f);lp.x=curX.toInt();lp.y=curY.toInt();lp.width=curW.toInt();lp.height=curH.toInt()
  orb.ampTarget=0.55f;orbNow=dp(28f);orbTarget=big
  var glided=false
  fun glide(){if(glided)return;glided=true
   handler.postDelayed({ // glide to top-left, small, caption beside
    val small=dp(56f)
    box.gravity=android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START;caption.visibility=android.view.View.VISIBLE;caption.text="Listening…"
    orbTarget=small
    setTarget(dp(10f),dp(46f),dp(310f),dp(86f),1f){listen()}
   },650)}
  setTarget(sw/2-big/2,sh/2-big/2,big,big,1f){glide()}
  handler.postDelayed({glide()},1600)}
 private fun listen(){endAfter=false;stage=4;orb.ampTarget=0.18f;sessionText="";sessionActive=true
  caption.text="Listening…"
  startRecognizer()}
 private fun muteBeep(mute:Boolean){
  try{val am=getSystemService(android.media.AudioManager::class.java)
   am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC,
    if(mute)android.media.AudioManager.ADJUST_MUTE else android.media.AudioManager.ADJUST_UNMUTE,0)
   am.adjustStreamVolume(android.media.AudioManager.STREAM_NOTIFICATION,
    if(mute)android.media.AudioManager.ADJUST_MUTE else android.media.AudioManager.ADJUST_UNMUTE,0)
  }catch(e:Exception){}}
 private fun startRecognizer(){
  if(!sessionActive)return
  try{recognizer?.cancel()}catch(e:Exception){}
  if(!SpeechRecognizer.isRecognitionAvailable(this)){sessionActive=false;speakBack("I cannot hear on this phone yet, Administrator.");return}
  recognizer=zenniRecognizer(this)
  recognizer?.setRecognitionListener(object:RecognitionListener{
   override fun onReadyForSpeech(p:Bundle?){muteBeep(false)}
   override fun onBeginningOfSpeech(){}
   override fun onRmsChanged(rms:Float){orb.ampTarget=((rms+2f)/11f).coerceIn(0.12f,1f)}
   override fun onBufferReceived(b:ByteArray?){}
   override fun onEndOfSpeech(){orb.ampTarget=0.14f}
   override fun onError(e:Int){orb.ampTarget=0.12f
    if(!sessionActive)return
    // 6=no speech,7=no match: quiet restart, slower. Others: tell Administrator once, stop loop
    caption.text="Ear error "+e+", Administrator."
    if(e==6||e==7)handler.postDelayed({if(sessionActive)caption.text="Listening…";startRecognizer()},1600)
    else{sessionActive=false}}
   override fun onResults(r:Bundle?){if(!sessionActive)return
    val t=r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
    if(t.isNotEmpty()){
     val low=" "+t.lowercase().replace("'","")+" "
     val endWords=listOf(" im done "," i am done "," thats all "," that is all "," done "," end "," bye "," goodbye "," finish "," finished ")
     val hit=endWords.firstOrNull{low.contains(it)}
     if(hit!=null){
      val before=t.lowercase().replace("'","").substringBefore(hit.trim()).trim()
      val full=(sessionText+" "+before).trim()
      sessionText=""
      cancelPending();sessionActive=false;endAfter=true
      try{recognizer?.cancel()}catch(e:Exception){}
      caption.text="…"
      if(full.isEmpty())speakBack("Bye, Administrator.") else answer(full)
      return}
     cancelPending()
     sessionText=(sessionText+" "+t).trim()
     caption.text="Listening…"
     schedulePending(2330,sessionText.trim())}
    if(sessionActive)handler.postDelayed({startRecognizer()},250)}
   override fun onPartialResults(r:Bundle?){val t=r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
    if(t.isNotBlank()){if(pendingRun!=null)cancelPending();if(typingMode&&Regex("(?i)\\bstop\\b").containsMatchIn(t)){typingMode=false;stopSwallow=true}}}
   override fun onEvent(t:Int,p:Bundle?){}})
  val i=Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{
   putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
   putExtra(RecognizerIntent.EXTRA_LANGUAGE,"en-US");putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
   putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true);putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1)
   putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,1500)
   putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,1500)}
  muteBeep(true)
  try{recognizer?.startListening(i)}catch(e:Exception){muteBeep(false);if(sessionActive)handler.postDelayed({startRecognizer()},600)}
  handler.postDelayed({muteBeep(false)},900)}
 private fun answer(t:String){
  val low=t.trim().lowercase().trimEnd('.','!')
  fun done(words:String="Done."){operateMode=true;confirmResume(words)}
  if(stopSwallow){stopSwallow=false
   val before=t.trim().substringBeforeLast("stop","").trim().trimEnd(',',' ')
   if(before.isNotBlank()&&before.lowercase()!="open message box")
    opCmd("op_type"){it.putExtra("text",before)}
   done("Stopped.");return}
  if(typingMode){
   when{
    low=="stop"||low.startsWith("stop ")||low.endsWith(" stop")->{typingMode=false;done("Stopped.")}
    low=="send"->{opCmd("op_send");done("Sent.")}
    low=="delete"||low=="delete all"->{opCmd("op_clear");done("Deleted.")}
    low=="back"->{typingMode=false;opCmd("op_back");done()}
    else->{opCmd("op_type"){it.putExtra("text",t.trim())};done("…")}}
   return}
  when{
   low=="back"||low=="go back"->{opCmd("op_back");done();return}
   low=="go home"||low=="home"->{opCmd("op_home");done();return}
   low in listOf("go to recent","go to recents","recent","recents","show recents","open recents")->{opCmd("op_recents");done();return}
   low in listOf("delete recent","delete recents","clear recents","delete all recents")->{opCmd("op_delete_recents");done("On it.");return}
   Regex("(?i)^scroll (up|down|left|right)( slowly| slow)?$").matches(low)->{
    opCmd("op_scroll"){it.putExtra("dir",low.split(" ")[1])};done("…");return}
   low.contains("open message box")||low.contains("tap message box")||low=="message box"->{
    opCmd("op_message_box");typingMode=true;done("Type away.");return}
   low=="send"->{opCmd("op_send");done("Sent.");return}
   low=="delete"->{opCmd("op_clear");done("Deleted.");return}
  }
  val tapIdx=Regex("(?i)^tap (?:chat )?(\\d+|one|two|three|four|five|six|seven|eight|nine|ten)$").find(low)
  if(tapIdx!=null){val words=mapOf("one" to 1,"two" to 2,"three" to 3,"four" to 4,"five" to 5,"six" to 6,"seven" to 7,"eight" to 8,"nine" to 9,"ten" to 10)
   val n=tapIdx.groupValues[1].toIntOrNull()?:words[tapIdx.groupValues[1]]?:1
   opCmd("op_tap_index"){it.putExtra("index",n)};done();return}
  val tapName=Regex("(?i)^tap (?:the )?(?:chat (?:with|named) )?(.+)$").find(low)
  if(tapName!=null&&!low.startsWith("tap message")){
   opCmd("op_tap_text"){it.putExtra("name",tapName.groupValues[1].trim())};done();return}
  caption.text="Searching…";orb.ampTarget=0.3f
  Thread{var out:String?=null
   try{out=kotlinx.coroutines.runBlocking{tryCommands(this@ZenniOrbService,t)}}catch(e:Exception){}
   var imgUrls:List<String> = emptyList();var searched=false
   if(out.isNullOrBlank()){try{
    val kp=getSharedPreferences("zenni_keys",Context.MODE_PRIVATE)
    val web=kotlinx.coroutines.runBlocking{webSearch(t,kp.getString("tavily","")?:"")}
    searched=web.isNotBlank()
    if(searched){imgUrls=try{kotlinx.coroutines.runBlocking{tavilyImages(t,kp.getString("tavily","")?:"")}}catch(e:Exception){emptyList()}
     if(imgUrls.size<6)imgUrls=(imgUrls+try{kotlinx.coroutines.runBlocking{ddgImages(t)}}catch(e:Exception){emptyList()}).distinct()
     if(imgUrls.size<6)imgUrls=(imgUrls+try{kotlinx.coroutines.runBlocking{openverseImages(t)}}catch(e:Exception){emptyList()}).distinct()
     imgUrls=imgUrls.take(6)}
    out=kotlinx.coroutines.runBlocking{deepBrain(kp.getString("groq","")?:"",kp.getString("openrouter","")?:"",kp.getString("cloudflare","")?:"",
      "48d3dbd9171bc63ab98f109b307c8dc0",kp.getString("gemini","")?:"",emptyList(),
      t+"\n\nSearch findings. Answer very short, maximum 3 short lines, straight to the point, own words, never copy:\n"+web.take(3500))}
    if(out.isNullOrBlank())out=if(web.isNotBlank())web.take(420) else reply(t,0)
   }catch(e:Exception){out=reply(t,0)}}
   var finalOut=(out?:"I am here, Administrator.").substringBefore("\nPDFURI::").take(if(searched)340 else 700)
   val actionWords=listOf("Done.","On it.","Opening it now.","Got it.","Right away.","There you go.")
   if(!searched&&Regex("(?i)^(open|launch|start|close|exit|turn|set|play|pause|stop|call|message|send)\\b").containsMatchIn(t.trim())&&finalOut.length<160)
    finalOut=actionWords.random()
   handler.post{if(searched)showResults(finalOut,imgUrls);speakBack(finalOut,!endAfter)}}.start()}
 private fun speakBack(text:String,resume:Boolean=false){orb.ampTarget=0.5f
  ZenniVoice.init(this)
  val words=text.split(" ");var shown=0
  val tick=object:Runnable{override fun run(){shown++
   caption.text=words.take(shown).joinToString(" ")
   if(shown<words.size)handler.postDelayed(this,190) else if(resume)handler.postDelayed({if(stage>=3){sessionActive=true;caption.text="Listening…";startRecognizer()}},700) else handler.postDelayed({retreat()},if(panel?.visibility==android.view.View.VISIBLE)14000 else 2600)}}
  handler.post(tick);handler.postDelayed({ZenniVoice.speak(text)},120)}
 private fun retreat(){hidePanel();caption.visibility=android.view.View.GONE;orb.iconMode=true;stage=0;orb.ampTarget=0.12f
  val sh=resources.displayMetrics.heightPixels
  box.gravity=android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.END;orbTarget=dp(54f);setTarget(resources.displayMetrics.widthPixels-dp(114f),sh*0.80f-dp(43f),dp(140f),dp(140f),0f)}
 override fun onDestroy(){try{wm.removeView(box)}catch(e:Exception){};try{panel?.let{wm.removeView(it)}}catch(e:Exception){};try{edgeView?.let{wm.removeView(it)}}catch(e:Exception){}
  try{recognizer?.destroy()}catch(e:Exception){};super.onDestroy()}
}

// ===== Zenni as default phone assistant (build 591) =====
class ZenniAssistService:android.service.voice.VoiceInteractionService(){
 override fun onReady(){super.onReady()}
}
class ZenniAssistSessionService:android.service.voice.VoiceInteractionSessionService(){
 override fun onNewSession(args:Bundle?):android.service.voice.VoiceInteractionSession{
  return object:android.service.voice.VoiceInteractionSession(this){
   override fun onHandleAssist(state:android.service.voice.VoiceInteractionSession.AssistState){
    try{val i=Intent(this@ZenniAssistSessionService,ZenniOrbService::class.java)
     i.action="com.administrator.zenni.DEPLOY";startService(i)}catch(e:Exception){
     try{startActivity(Intent(this@ZenniAssistSessionService,MainActivity::class.java)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}catch(e2:Exception){}}
    finish()}
   override fun onHandleScreenshot(screenshot:android.graphics.Bitmap?){}
  }}}
class ZenniRecognitionService:android.speech.RecognitionService(){
 override fun onStartListening(recognizerIntent:Intent?,listener:Callback?){
  try{listener?.error(SpeechRecognizer.ERROR_CLIENT)}catch(e:Exception){}}
 override fun onCancel(listener:Callback?){}
 override fun onStopListening(listener:Callback?){}
}

class EdgePulseView(ctx:Context):android.view.View(ctx){
 private val start=System.currentTimeMillis()
 private val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{
  style=android.graphics.Paint.Style.STROKE}
 override fun onDraw(c:android.graphics.Canvas){
  val t=(System.currentTimeMillis()-start)/1000f
  // heartbeat: strong beat, small beat, rest
  val ph=t%1.15f
  val beat=Math.exp(-Math.pow((ph-0.12)/0.09,2.0))+0.55*Math.exp(-Math.pow((ph-0.38)/0.08,2.0))
  val fade=if(t>1.9f)(2.4f-t)/0.5f else 1f
  val a=(beat*fade).coerceIn(0.0,1.0)
  val d=resources.displayMetrics.density
  for(i in 0..2){
   paint.strokeWidth=(3f+i*7f)*d*(0.6f+0.7f*a.toFloat())
   paint.color=android.graphics.Color.argb((a*(150-i*45)).toInt().coerceIn(0,255),150,90,255)
   val inset=paint.strokeWidth/2f
   c.drawRoundRect(inset,inset,width-inset,height-inset,42f*d,42f*d,paint)}
  if(t<2.4f)postInvalidateOnAnimation()}}
