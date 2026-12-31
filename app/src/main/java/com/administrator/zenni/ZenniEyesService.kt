package com.administrator.zenni
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class ZenniEyesService:AccessibilityService(){
 private var lastSave=0L
 private val cmdReceiver=object:BroadcastReceiver(){
  override fun onReceive(c:Context,i:Intent){
   when(i.getStringExtra("cmd")){
    "screenshot"->if(Build.VERSION.SDK_INT>=28)performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
    "home"->performGlobalAction(GLOBAL_ACTION_HOME)
    "back"->performGlobalAction(GLOBAL_ACTION_BACK)
    "clear_recents"->{performGlobalAction(GLOBAL_ACTION_RECENTS)
     Handler(Looper.getMainLooper()).postDelayed({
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
 override fun onDestroy(){try{unregisterReceiver(cmdReceiver)}catch(e:Exception){};super.onDestroy()}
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
