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
 private var scrollPhase=0
 private var bubbleExpanded=false
 private var bubbleLp:WindowManager.LayoutParams?=null

 private inner class CursorView(c:Context,val mode:String,val x1:Float,val y1:Float,val x2:Float,val y2:Float):View(c){
  private val startAt=System.currentTimeMillis()
  private val duration=800L
  override fun onDraw(canvas:Canvas){
   super.onDraw(canvas)
   val t=((System.currentTimeMillis()-startAt).toFloat()/duration).coerceIn(0f,1f)
   // cursor travels: swipe = start to end; tap = arrives, presses, releases
   val travel=if(mode=="swipe")t else (t/0.55f).coerceAtMost(1f)
   val ease=travel*travel*(3f-2f*travel)
   val fromX=if(mode=="swipe")x1 else x2-260f
   val fromY=if(mode=="swipe")y1 else y2+300f
   val cx=fromX+(x2-fromX)*ease
   val cy=fromY+(y2-fromY)*ease
   val press=if(mode=="tap"&&t in 0.55f..0.8f)0.82f else 1f
   val size=92f*press
   // classic arrow cursor, white fill, black outline, tip at top-left
   val path=Path().apply{
    moveTo(cx,cy)
    lineTo(cx,cy+size)
    lineTo(cx+size*0.30f,cy+size*0.72f)
    lineTo(cx+size*0.46f,cy+size*1.08f)
    lineTo(cx+size*0.62f,cy+size*1.0f)
    lineTo(cx+size*0.47f,cy+size*0.66f)
    lineTo(cx+size*0.78f,cy+size*0.66f)
    close()
   }
   val fill=Paint().apply{style=Paint.Style.FILL;color=Color.WHITE;isAntiAlias=true}
   val stroke=Paint().apply{style=Paint.Style.STROKE;color=Color.BLACK;strokeWidth=7f;strokeJoin=Paint.Join.ROUND;isAntiAlias=true}
   canvas.drawPath(path,fill)
   canvas.drawPath(path,stroke)
   if(t<1f)postInvalidateDelayed(16)
  }
 }
 private fun showRay(mode:String,x1:Float,y1:Float,x2:Float,y2:Float){
  try{
   hidePulse()
   val wm=getSystemService(Context.WINDOW_SERVICE) as WindowManager
   val v=CursorView(this,mode,x1,y1,x2,y2)
   val type=if(Build.VERSION.SDK_INT>=26)WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
   val lp=WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT,type,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT)
   wm.addView(v,lp);pulseView=v;pulseOn=true
   handler.postDelayed({hidePulse()},900)
  }catch(ex:Exception){}
 }
 private fun showSwipeRay(){
  val w=resources.displayMetrics.widthPixels.toFloat()
  val h=resources.displayMetrics.heightPixels.toFloat()
  showRay("swipe",w*0.5f,h*0.72f,w*0.5f,h*0.38f)
 }
 private fun showTapRay(x:Float,y:Float){showRay("tap",x,y,x,y)}
 private fun hidePulse(){
  pulseOn=false
  try{val wm=getSystemService(Context.WINDOW_SERVICE) as WindowManager;pulseView?.let{wm.removeView(it)}}catch(ex:Exception){}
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
  bubbleExpanded=false
  drawBubble()
 }
 private fun drawBubble(){
  try{
   val wm=getSystemService(Context.WINDOW_SERVICE) as WindowManager
   bubble?.let{try{wm.removeView(it)}catch(e:Exception){}}
   val prefs=getSharedPreferences("zenni_eyes_ui",Context.MODE_PRIVATE)
   val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(Color.parseColor(if(bubbleExpanded)"#2A1454" else "#4C1D95"))
    setPadding(if(bubbleExpanded)18 else 10,if(bubbleExpanded)14 else 10,if(bubbleExpanded)18 else 10,if(bubbleExpanded)14 else 10)}
   if(bubbleExpanded){
    val title=TextView(this).apply{text="Zenni · Grok hunt";setTextColor(Color.WHITE);textSize=13f}
    status=TextView(this).apply{text="Watching Grok…";setTextColor(Color.parseColor("#D9C7FF"));textSize=11f}
    val scrollBtn=Button(this).apply{text="Auto Scroll";setOnClickListener{startAutoHunt()}}
    val stopBtn=Button(this).apply{text="Stop + Return";setOnClickListener{finishHunt()}}
    box.addView(title);box.addView(status);box.addView(scrollBtn);box.addView(stopBtn)
   } else {
    status=null
    val tab=TextView(this).apply{text="Z";setTextColor(Color.WHITE);textSize=16f;gravity=Gravity.CENTER}
    box.addView(tab)
   }
   val type=if(Build.VERSION.SDK_INT>=26)WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
   val lp=WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,type,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT)
   lp.gravity=Gravity.END or Gravity.CENTER_VERTICAL;lp.x=0;lp.y=prefs.getInt("tab_y",0)
   bubbleLp=lp
   var downY=0f;var startY=0;var moved=false
   box.setOnTouchListener{_,ev->
    when(ev.action){
     android.view.MotionEvent.ACTION_DOWN->{downY=ev.rawY;startY=lp.y;moved=false;true}
     android.view.MotionEvent.ACTION_MOVE->{
      val dy=(ev.rawY-downY).toInt()
      if(kotlin.math.abs(dy)>24){moved=true;lp.y=startY+dy
       try{wm.updateViewLayout(box,lp)}catch(e:Exception){}}
      true}
     android.view.MotionEvent.ACTION_UP->{
      if(moved){prefs.edit().putInt("tab_y",lp.y).apply()}
      else if(!bubbleExpanded){bubbleExpanded=true;drawBubble();scheduleCollapse()}
      true}
     else->false}}
   box.setOnLongClickListener{if(!bubbleExpanded){finishHunt();true}else false}
   wm.addView(box,lp);bubble=box
  }catch(e:Exception){toast("Zenni tab could not float, Administrator.")}
 }
 private fun scheduleCollapse(){
  handler.postDelayed({
   if(bubble!=null&&bubbleExpanded){bubbleExpanded=false;drawBubble()}
  },4000)
 }
 private fun hideBubble(){
  try{val wm=getSystemService(Context.WINDOW_SERVICE) as WindowManager;bubble?.let{wm.removeView(it)}}catch(e:Exception){}
  bubble=null;status=null;bubbleExpanded=false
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
  autoRunning=true;lastTextLen=0;stablePolls=0;noNewScrolls=0;autoScrolls=0;scrollPhase=0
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
 private fun swipeReal(down:Boolean){
  try{
   val w=resources.displayMetrics.widthPixels.toFloat()
   val h=resources.displayMetrics.heightPixels.toFloat()
   val y1=if(down)h*0.38f else h*0.72f
   val y2=if(down)h*0.72f else h*0.38f
   showRay("swipe",w*0.5f,y1,w*0.5f,y2)
   handler.postDelayed({
    try{
     val path=Path().apply{moveTo(w*0.5f,y1);lineTo(w*0.5f,y2)}
     val gesture=GestureDescription.Builder()
      .addStroke(GestureDescription.StrokeDescription(path,0,450)).build()
     dispatchGesture(gesture,null,null)
    }catch(e:Exception){}
   },350)
  }catch(e:Exception){}
 }
 private fun autoScrollStep(){
  if(!autoRunning)return
  val beforeText=collectText()
  captureNow()
  val gained=GrokHunt.capture.lines().size
  if(autoScrolls>=24){
   autoRunning=false
   setStatus("Hunt done · "+GrokHunt.screens+" screens · "+topicHits()+" lines about your topic")
   toast("Grok hunt done, Administrator.")
   handler.postDelayed({finishHunt()},1600)
   return
  }
  autoScrolls++
  val down=scrollPhase==0
  setStatus(if(down)"Going to the start of Grok's answer…" else "Reading down through the answer…")
  swipeReal(down)
  handler.postDelayed({
   if(!autoRunning)return@postDelayed
   val afterText=collectText()
   val moved=afterText!=beforeText
   if(!moved){
    noNewScrolls++
    if(scrollPhase==0){scrollPhase=1;noNewScrolls=0;setStatus("Top reached. Now reading down.")}
    else if(noNewScrolls>=2){
     autoRunning=false
     setStatus("Hunt done · "+GrokHunt.screens+" screens · "+topicHits()+" lines about your topic")
     toast("Grok hunt done, Administrator.")
     handler.postDelayed({finishHunt()},1600)
     return@postDelayed
    } else setStatus("Screen did not move. Trying again…")
   } else noNewScrolls=0
   handler.postDelayed({autoScrollStep()},900)
  },1600)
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


 // ===== voice operation with cursor (build 595) =====
 private fun opSwipe(x1:Float,y1:Float,x2:Float,y2:Float,dur:Long=900){
  showRay("swipe",x1,y1,x2,y2)
  try{val p=Path();p.moveTo(x1,y1);p.lineTo(x2,y2)
   dispatchGesture(GestureDescription.Builder()
    .addStroke(GestureDescription.StrokeDescription(p,120,dur)).build(),null,null)}catch(ex:Exception){}}
 private fun opTapXY(x:Float,y:Float){
  showRay("tap",x,y,x,y)
  handler.postDelayed({try{val p=Path();p.moveTo(x,y)
   dispatchGesture(GestureDescription.Builder()
    .addStroke(GestureDescription.StrokeDescription(p,0,90)).build(),null,null)}catch(ex:Exception){}},650)}
 private fun allNodes():List<AccessibilityNodeInfo>{
  val out=mutableListOf<AccessibilityNodeInfo>()
  fun walk(n:AccessibilityNodeInfo?,d:Int){if(n==null||d>16)return;out.add(n)
   for(k in 0 until n.childCount)walk(n.getChild(k),d+1)}
  try{walk(rootInActiveWindow,0)}catch(ex:Exception){}
  return out}
 private fun nodeLabel(n:AccessibilityNodeInfo)=
  ((n.text?.toString()?:"")+" "+(n.contentDescription?.toString()?:"")).trim()
 private fun tapNode(n:AccessibilityNodeInfo){val r=Rect();n.getBoundsInScreen(r)
  opTapXY(((r.left+r.right)/2).toFloat(),((r.top+r.bottom)/2).toFloat())}
 private fun editNode():AccessibilityNodeInfo?=
  allNodes().firstOrNull{it.isEditable&&it.isFocused}?:allNodes().firstOrNull{it.isEditable}
 private fun opScroll(dir:String){
  val w=resources.displayMetrics.widthPixels.toFloat();val h=resources.displayMetrics.heightPixels.toFloat()
  when(dir){
   "up"->opSwipe(w/2,h*0.72f,w/2,h*0.30f)
   "down"->opSwipe(w/2,h*0.30f,w/2,h*0.72f)
   "left"->opSwipe(w*0.82f,h/2,w*0.18f,h/2)
   "right"->opSwipe(w*0.18f,h/2,w*0.82f,h/2)}}
 private fun deleteRecentsLoop(left:Int,lastSig:String,same:Int){
  if(left<=0)return
  val sig=allNodes().joinToString("|"){nodeLabel(it)}.take(600)
  val low=sig.lowercase()
  if(low.contains("no recent")||low.contains("no items")||same>=2)return
  val w=resources.displayMetrics.widthPixels.toFloat();val h=resources.displayMetrics.heightPixels.toFloat()
  opSwipe(w/2,h*0.62f,w/2,h*0.08f,650)
  handler.postDelayed({deleteRecentsLoop(left-1,sig,if(sig==lastSig)same+1 else 0)},950)}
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

    "op_scroll"->opScroll(i.getStringExtra("dir")?:"up")
    "op_back"->performGlobalAction(GLOBAL_ACTION_BACK)
    "op_home"->performGlobalAction(GLOBAL_ACTION_HOME)
    "op_recents"->performGlobalAction(GLOBAL_ACTION_RECENTS)
    "op_tap_text"->{val name=(i.getStringExtra("name")?:"").lowercase()
     val n=allNodes().filter{nodeLabel(it).lowercase().contains(name)}
      .minByOrNull{nodeLabel(it).length}
     if(n!=null)tapNode(n)}
    "op_tap_index"->{val idx=i.getIntExtra("index",1)
     val w=resources.displayMetrics.widthPixels
     val rows=allNodes().filter{val r=Rect();it.getBoundsInScreen(r)
       it.isClickable&&(r.right-r.left)>w*0.55&&(r.bottom-r.top)>90&&r.top>150}
      .sortedBy{val r=Rect();it.getBoundsInScreen(r);r.top}
     rows.getOrNull(idx-1)?.let{tapNode(it)}}
    "op_message_box"->{editNode()?.let{tapNode(it)}}
    "op_type"->{val add=i.getStringExtra("text")?:"";val n=editNode()
     if(n!=null){val cur=n.text?.toString()?:""
      val base=if(cur.lowercase().startsWith("message")||cur.lowercase().startsWith("type"))"" else cur
      val b=Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
       (base+" "+add).trim())
      n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b)}}
    "op_clear"->{val n=editNode();if(n!=null){val b=Bundle()
      b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"")
      n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b)}}
    "op_send"->{val n=allNodes().firstOrNull{val l=nodeLabel(it).lowercase()
       l=="send"||l.contains("send message")||l.contains("send button")}
     if(n!=null)tapNode(n) else {val w=resources.displayMetrics.widthPixels.toFloat()
       val h=resources.displayMetrics.heightPixels.toFloat();opTapXY(w*0.92f,h*0.93f)}}
    "op_delete_recents"->{performGlobalAction(GLOBAL_ACTION_RECENTS)
     handler.postDelayed({deleteRecentsLoop(25,"",0)},1300)}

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
