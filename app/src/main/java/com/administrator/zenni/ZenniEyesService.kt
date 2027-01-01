package com.administrator.zenni
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

class ZenniEyesService:AccessibilityService(){
 private var lastSave=0L
 private var bubble:LinearLayout?=null
 private var status:TextView?=null
 private var saveAllowed=true
 private var huntTopic=""
 private val handler=Handler(Looper.getMainLooper())
 private var pulseView:View?=null
 private var pulseOn=false
 private var autoRunning=false
 private var lastTextLen=0
 private var stablePolls=0
 private var noNewScrolls=0
 private var autoScrolls=0

 private inner class RayView(c:Context,val mode:String,val x1:Float,val y1:Float,val x2:Float,val y2:Float):View(c){
  private val startAt=System.currentTimeMillis()
  private val duration=850L
  override fun onDraw(canvas:Canvas){
   super.onDraw(canvas)
   val t=((System.currentTimeMillis()-startAt).toFloat()/duration).coerceIn(0f,1f)
   val fade=if(t<0.75f)1f else 1f-(t-0.75f)/0.25f
   if(mode=="swipe"){
    // head travels from start to end; glowing trail follows behind it
    val hx=x1+(x2-x1)*t;val hy=y1+(y2-y1)*t
    val tailT=(t-0.45f).coerceAtLeast(0f)
    val tx=x1+(x2-x1)*tailT;val ty=y1+(y2-y1)*tailT
    for((width,alpha) in listOf(46f to 40,26f to 90,12f to 170,5f to 255)){
     val p=Paint().apply{style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeWidth=width;isAntiAlias=true
      color=Color.argb((alpha*fade).toInt(),167,139,250)}
     canvas.drawLine(tx,ty,hx,hy,p)
    }
    for((radius,alpha) in listOf(52f to 50,32f to 110,16f to 220)){
     val p=Paint().apply{style=Paint.Style.FILL;isAntiAlias=true
      color=Color.argb((alpha*fade).toInt(),216,180,254)}
     canvas.drawCircle(hx,hy,radius,p)
    }
    val core=Paint().apply{style=Paint.Style.FILL;isAntiAlias=true;color=Color.argb((255*fade).toInt(),255,255,255)}
    canvas.drawCircle(hx,hy,7f,core)
   }else{
    // tap: rays strike inward, then rings pulse outward from the point
    for(i in 0 until 8){
     val ang=Math.PI*2*i/8
     val outer=120f*(1f-t)+34f
     val inner=26f
     val p=Paint().apply{style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeWidth=7f;isAntiAlias=true
      color=Color.argb((200*fade).toInt(),196,181,253)}
     canvas.drawLine(
      x1+(kotlin.math.cos(ang)*outer).toFloat(),y1+(kotlin.math.sin(ang)*outer).toFloat(),
      x1+(kotlin.math.cos(ang)*inner).toFloat(),y1+(kotlin.math.sin(ang)*inner).toFloat(),p)
    }
    for(k in 0 until 3){
     val rt=((t+k*0.22f)%1f)
     val radius=18f+rt*95f
     val p=Paint().apply{style=Paint.Style.STROKE;strokeWidth=8f-rt*5f;isAntiAlias=true
      color=Color.argb(((1f-rt)*230*fade).toInt(),167,139,250)}
     canvas.drawCircle(x1,y1,radius,p)
    }
    for((radius,alpha) in listOf(44f to 60,26f to 130,13f to 235)){
     val p=Paint().apply{style=Paint.Style.FILL;isAntiAlias=true
      color=Color.argb((alpha*fade).toInt(),216,180,254)}
     canvas.drawCircle(x1,y1,radius,p)
    }
    val core=Paint().apply{style=Paint.Style.FILL;isAntiAlias=true;color=Color.argb((255*fade).toInt(),255,255,255)}
    canvas.drawCircle(x1,y1,6f,core)
   }
   if(t<1f)postInvalidateDelayed(16)
  }
 }
 private fun showRay(mode:String,x1:Float,y1:Float,x2:Float,y2:Float){
  try{
   hidePulse()
   val wm=getSystemService(Context.WINDOW_SERVICE) as WindowManager
   val v=RayView(this,mode,x1,y1,x2,y2)
   val type=if(Build.VERSION.SDK_INT>=26)WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
   val lp=WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT,type,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT)
   wm.addView(v,lp);pulseView=v;pulseOn=true
   handler.postDelayed({hidePulse()},950)
  }catch(e:Exception){}
 }
 private fun showSwipeRay(){
  val w=resources.displayMetrics.widthPixels.toFloat()
  val h=resources.displayMetrics.heightPixels.toFloat()
  showRay("swipe",w*0.5f,h*0.72f,w*0.5f,h*0.38f)
 }
 private fun showTapRay(x:Float,y:Float){showRay("tap",x,y,x,y)}
 private fun hidePulse(){
  pulseOn=false
  try{val wm=getSystemService(Context.WINDOW_SERVICE) as WindowManager;pulseView?.let{wm.removeView(it)}}catch(e:Exception){}
  pulseView=null
 }
 private fun topicHits():Int{
  val words=huntTopic.lowercase().split(Regex("[^a-z0-9]+")).filter{it.length>3}
  if(words.isEmpty())return 0
  return GrokHunt.capture.lines().count{line->words.any{line.lowercase().contains(it)}}
 }

 private fun toast(msg:String){try{Toast.makeText(this,msg,Toast.LENGTH_SHORT).show()}catch(e:Exception){}}
 private fun setStatus(msg:String){try{status?.text=msg}catch(e:Exception){}}

 private fun showBubble(){
  if(bubble!=null)return
  try{
   val wm=getSystemService(Context.WINDOW_SERVICE) as WindowManager
   val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(Color.parseColor("#2A1454"));setPadding(18,14,18,14)}
   val title=TextView(this).apply{text="Zenni · Grok hunt";setTextColor(Color.WHITE);textSize=13f}
   status=TextView(this).apply{text="Watching Grok…";setTextColor(Color.parseColor("#D9C7FF"));textSize=11f}
   val scrollBtn=Button(this).apply{text="Auto Scroll";setOnClickListener{startAutoHunt()}}
   val stopBtn=Button(this).apply{text="Stop + Return";setOnClickListener{finishHunt()}}
   box.addView(title);box.addView(status);box.addView(scrollBtn);box.addView(stopBtn)
   val type=if(Build.VERSION.SDK_INT>=26)WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
   val lp=WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,type,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT)
   lp.gravity=Gravity.END or Gravity.CENTER_VERTICAL;lp.x=8
   wm.addView(box,lp);bubble=box
  }catch(e:Exception){toast("Zenni bubble could not float, Administrator.")}
 }
 private fun hideBubble(){
  try{val wm=getSystemService(Context.WINDOW_SERVICE) as WindowManager;bubble?.let{wm.removeView(it)}}catch(e:Exception){}
  bubble=null;status=null
 }

 private fun collectText():String{
  val root=rootInActiveWindow?:return ""
  val lines=mutableListOf<String>();val seen=mutableSetOf<String>()
  val junk=setOf("grok","ask anything","send","home","search","notifications","messages","premium","subscribe","sign in","log in","new chat","history","share","copy","like","dislike","regenerate")
  fun walk(n:AccessibilityNodeInfo?,depth:Int){
   if(n==null||depth>18)return
   val t=(n.text?.toString()?: "").trim()
   if(t.length>=3&&t.lowercase() !in junk&&!n.isEditable){
    for(part in t.lines()){val p=part.trim();if(p.length>=3&&seen.add(p.lowercase()))lines.add(p)}
   }
   for(i in 0 until n.childCount)walk(n.getChild(i),depth+1)
  }
  walk(root,0)
  return lines.joinToString("\n")
 }
 private fun captureNow():Int{
  val text=collectText()
  if(text.isBlank()){setStatus("I see no readable text yet.");return 0}
  val existing=GrokHunt.capture.lines().map{it.trim().lowercase()}.toSet()
  val fresh=text.lines().filter{it.trim().lowercase() !in existing}
  if(fresh.isNotEmpty()){
   GrokHunt.capture=(GrokHunt.capture+"\n"+fresh.joinToString("\n")).trim()
  }
  GrokHunt.screens++
  if(saveAllowed){
   getSharedPreferences("zenni_grok",Context.MODE_PRIVATE).edit()
    .putString("topic",huntTopic).putString("capture",GrokHunt.capture.take(30000))
    .putLong("time",System.currentTimeMillis()).apply()
  }
  setStatus("Captured screen "+GrokHunt.screens+" · "+fresh.size+" new lines · "+topicHits()+" about your topic")
  return fresh.size
 }
 private fun startAutoHunt(){
  if(autoRunning)return
  autoRunning=true;lastTextLen=0;stablePolls=0;noNewScrolls=0;autoScrolls=0
  setStatus("Waiting for Grok to finish…")
  handler.postDelayed({pollAnswer()},2500)
 }
 private fun pollAnswer(){
  if(!autoRunning)return
  val len=collectText().length
  if(len>lastTextLen+20){lastTextLen=len;stablePolls=0;setStatus("Grok is still writing…")}
  else stablePolls++
  if(stablePolls<2){handler.postDelayed({pollAnswer()},2000);return}
  setStatus("Answer settled. Hunting by myself…")
  autoScrollStep()
 }
 private fun autoScrollStep(){
  if(!autoRunning)return
  val before=GrokHunt.capture.lines().size
  captureNow()
  val gained=GrokHunt.capture.lines().size-before
  if(autoScrolls>0&&gained==0)noNewScrolls++ else noNewScrolls=0
  if(noNewScrolls>=2||autoScrolls>=15){
   autoRunning=false
   setStatus("Hunt done · "+GrokHunt.screens+" screens · "+topicHits()+" lines about your topic")
   toast("Grok hunt done, Administrator.")
   handler.postDelayed({finishHunt()},1600)
   return
  }
  autoScrolls++
  showSwipeRay()
  handler.postDelayed({
   try{
    val w=resources.displayMetrics.widthPixels.toFloat()
    val h=resources.displayMetrics.heightPixels.toFloat()
    val path=Path().apply{moveTo(w*0.5f,h*0.72f);lineTo(w*0.5f,h*0.38f)}
    val gesture=GestureDescription.Builder()
     .addStroke(GestureDescription.StrokeDescription(path,0,450)).build()
    dispatchGesture(gesture,null,null)
   }catch(e:Exception){}
   handler.postDelayed({autoScrollStep()},1700)
  },350)
 }
 private fun captureThenScroll(){
  showSwipeRay()
  captureNow()
  handler.postDelayed({
   try{
    val w=resources.displayMetrics.widthPixels.toFloat()
    val h=resources.displayMetrics.heightPixels.toFloat()
    val path=Path().apply{moveTo(w*0.5f,h*0.72f);lineTo(w*0.5f,h*0.38f)}
    val gesture=GestureDescription.Builder()
     .addStroke(GestureDescription.StrokeDescription(path,0,450)).build()
    dispatchGesture(gesture,null,null)
    handler.postDelayed({captureNow()},1400)
   }catch(e:Exception){setStatus("Scroll failed. Swipe yourself, then tap again.")}
  },500)
 }
 private fun finishHunt(){
  autoRunning=false;hidePulse()
  captureNow();GrokHunt.active=false;hideBubble()
  toast("Grok hunt saved, Administrator.")
  try{
   val i=Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
   startActivity(i)
  }catch(e:Exception){}
 }

 private fun findEditable(n:AccessibilityNodeInfo?,depth:Int=0):AccessibilityNodeInfo?{
  if(n==null||depth>18)return null
  if(n.isEditable||(n.className?.toString()?:"").contains("EditText"))return n
  for(i in 0 until n.childCount){val f=findEditable(n.getChild(i),depth+1);if(f!=null)return f}
  return null
 }
 private fun findSend(n:AccessibilityNodeInfo?,depth:Int=0):AccessibilityNodeInfo?{
  if(n==null||depth>18)return null
  val label=((n.text?.toString()?:"")+" "+(n.contentDescription?.toString()?:"")).lowercase()
  if(n.isClickable&&(label.contains("send")||label.contains("submit")))return n
  for(i in 0 until n.childCount){val f=findSend(n.getChild(i),depth+1);if(f!=null)return f}
  return null
 }
 private fun clickNode(n:AccessibilityNodeInfo?):Boolean{
  var node=n;var hops=0
  while(node!=null&&hops<4){
   if(node.isClickable&&node.performAction(AccessibilityNodeInfo.ACTION_CLICK))return true
   node=node.parent;hops++
  }
  return false
 }
 private fun tapAt(x:Float,y:Float){
  try{
   val path=Path().apply{moveTo(x,y)}
   val gesture=GestureDescription.Builder()
    .addStroke(GestureDescription.StrokeDescription(path,0,90)).build()
   dispatchGesture(gesture,null,null)
  }catch(e:Exception){}
 }
 private fun pressSend(attempt:Int){
  try{
   val root=rootInActiveWindow
   val labelled=findSend(root)
   if(labelled!=null){val lr=Rect();labelled.getBoundsInScreen(lr);showTapRay(lr.centerX().toFloat(),lr.centerY().toFloat());if(clickNode(labelled)){setStatus("Sent. Watching Grok answer…");startAutoHunt();return}}
   val box=findEditable(root)
   val boxRect=Rect();box?.getBoundsInScreen(boxRect)
   val w=resources.displayMetrics.widthPixels
   val h=resources.displayMetrics.heightPixels
   val candidates=mutableListOf<Pair<AccessibilityNodeInfo,Rect>>()
   val banned=listOf("mic","voice","speak","attach","plus","camera","image","photo","gallery","file","emoji","keyboard","mode","think","deepsearch","deep search","fun","regular","search","close","back","menu","history","new chat","share","copy")
   fun walk(n:AccessibilityNodeInfo?,depth:Int){
    if(n==null||depth>18)return
    if(n.isClickable&&n.isVisibleToUser){
     val r=Rect();n.getBoundsInScreen(r)
     val label=((n.text?.toString()?:"")+" "+(n.contentDescription?.toString()?:"")).lowercase().trim()
     val nearBox=box==null||(r.centerY()>boxRect.top-h/6&&r.centerY()<boxRect.bottom+h/8)
     val rightSide=r.centerX()>w*0.68
     val small=r.width() in 20..(w/3)&&r.height() in 20..(h/6)
     val bottomHalf=r.centerY()>h*0.45
     if(nearBox&&rightSide&&small&&bottomHalf&&banned.none{label.contains(it)}&&label.length<24)
      candidates.add(n to r)
    }
    for(i in 0 until n.childCount)walk(n.getChild(i),depth+1)
   }
   walk(root,0)
   // best: closest to the text box row, furthest right
   val sorted=candidates.sortedWith(compareBy<Pair<AccessibilityNodeInfo,Rect>>{
    if(box==null)0 else kotlin.math.abs(it.second.centerY()-boxRect.centerY())
   }.thenByDescending{it.second.centerX()})
   val best=sorted.firstOrNull()
   if(best!=null){
    val r=best.second
    showTapRay(best.second.centerX().toFloat(),best.second.centerY().toFloat());if(clickNode(best.first)){setStatus("Sent by position. Watching Grok…");startAutoHunt();return}
    showTapRay(r.centerX().toFloat(),r.centerY().toFloat());tapAt(r.centerX().toFloat(),r.centerY().toFloat())
    setStatus("Tapped send spot. Watching Grok…");startAutoHunt();return
   }
   if(attempt<5){
    setStatus("Hunting send button… try "+(attempt+1))
    handler.postDelayed({pressSend(attempt+1)},900)
   }else{
    // last resort: tap far right of the input row
    if(box!=null&&boxRect.width()>0){
     showTapRay(w*0.93f,boxRect.centerY().toFloat());tapAt(w*0.93f,boxRect.centerY().toFloat())
     setStatus("Tapped input-row end. Hunting if it sent…");startAutoHunt()
    }else setStatus("Send button not found. Tap send yourself, Administrator.")
   }
  }catch(e:Exception){
   if(attempt<5)handler.postDelayed({pressSend(attempt+1)},900)
   else setStatus("Send hunt failed. Tap send yourself, Administrator.")
  }
 }
 private fun typeIntoGrok(prompt:String,attempt:Int){
  try{
   val root=rootInActiveWindow
   val box=findEditable(root)
   if(box==null){
    if(attempt<5)handler.postDelayed({typeIntoGrok(prompt,attempt+1)},1200)
    else{setStatus("I cannot find Grok's text box. Tap it and paste.");toast("Tap Grok's text box, Administrator. I could not find it.")}
    return
   }
   box.performAction(AccessibilityNodeInfo.ACTION_CLICK)
   val args=Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,prompt)}
   val ok=box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args)
   if(!ok){setStatus("Typing refused. Long-press and paste.");return}
   handler.postDelayed({pressSend(0)},900)
  }catch(e:Exception){setStatus("Typing failed. Tap the box yourself.")}
 }

 private val cmdReceiver=object:BroadcastReceiver(){
  override fun onReceive(c:Context,i:Intent){
   when(i.getStringExtra("cmd")){
    "screenshot"->if(Build.VERSION.SDK_INT>=28)performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
    "home"->performGlobalAction(GLOBAL_ACTION_HOME)
    "back"->performGlobalAction(GLOBAL_ACTION_BACK)
    "grok_start"->{
     huntTopic=i.getStringExtra("topic")?:""
     saveAllowed=i.getBooleanExtra("save",true)
     GrokHunt.topic=huntTopic;GrokHunt.capture="";GrokHunt.screens=0;GrokHunt.active=true
     showBubble();setStatus("Finding Grok's text box…")
     handler.postDelayed({typeIntoGrok(i.getStringExtra("prompt")?:"",0)},900)
    }
    "grok_stop"->finishHunt()
    "clear_recents"->{performGlobalAction(GLOBAL_ACTION_RECENTS)
     handler.postDelayed({
      try{val root=rootInActiveWindow
       fun find(n:AccessibilityNodeInfo?):AccessibilityNodeInfo?{
        if(n==null)return null
        val t=(n.text?.toString()?:"").lowercase();val d=(n.contentDescription?.toString()?:"").lowercase()
        if(t.contains("clear all")||t.contains("close all")||d.contains("clear all")||d.contains("close all"))return n
        for(k in 0 until n.childCount){val f=find(n.getChild(k));if(f!=null)return f}
        return null}
       var node=find(root);var hops=0
       while(node!=null&&!node.isClickable&&hops<4){node=node.parent;hops++}
       node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
      }catch(e:Exception){}
     },1000)}
   }
  }
 }
 override fun onServiceConnected(){
  try{
   val f=IntentFilter("com.administrator.zenni.CMD")
   if(Build.VERSION.SDK_INT>=33)registerReceiver(cmdReceiver,f,Context.RECEIVER_NOT_EXPORTED) else registerReceiver(cmdReceiver,f)
  }catch(e:Exception){}
 }
 override fun onDestroy(){autoRunning=false;hidePulse();hideBubble();try{unregisterReceiver(cmdReceiver)}catch(e:Exception){};super.onDestroy()}
 override fun onAccessibilityEvent(event:AccessibilityEvent?){
  val now=System.currentTimeMillis(); if(now-lastSave<1200)return; lastSave=now
  try{
   val root=rootInActiveWindow?:return
   val pkg=root.packageName?.toString()?:""
   if(pkg=="com.administrator.zenni")return
   val out=StringBuilder(); out.append("App: ").append(pkg).append("\n")
   val seen=mutableSetOf<String>()
   fun walk(n:AccessibilityNodeInfo?,depth:Int){
    if(n==null||depth>14||out.length>3800)return
    val text=(n.text?.toString()?:"").trim()
    val desc=(n.contentDescription?.toString()?:"").trim()
    val label=if(text.isNotBlank())text else desc
    if(label.isNotBlank()&&label.length<160){
     val r=Rect(); n.getBoundsInScreen(r)
     val cx=(r.left+r.right)/2; val cy=(r.top+r.bottom)/2
     val w=resources.displayMetrics.widthPixels.coerceAtLeast(1)
     val h=resources.displayMetrics.heightPixels.coerceAtLeast(1)
     val horiz=if(cx<w/3)"left" else if(cx>2*w/3)"right" else "centre"
     val vert=if(cy<h/3)"top" else if(cy>2*h/3)"bottom" else "middle"
     val kind=if(n.isClickable)"button" else "text"
     val line=kind+" at "+vert+" "+horiz+": \""+label+"\""
     if(seen.add(line))out.append(line).append("\n")
    }
    for(i in 0 until n.childCount)walk(n.getChild(i),depth+1)
   }
   walk(root,0)
   if(out.length>20)getSharedPreferences("zenni_eyes",Context.MODE_PRIVATE).edit().putString("screen_map",out.toString()).putLong("screen_time",now).apply()
  }catch(e:Exception){}
 }
 override fun onInterrupt(){}
}
