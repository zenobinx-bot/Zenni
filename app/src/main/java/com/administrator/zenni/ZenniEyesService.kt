package com.administrator.zenni
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class ZenniEyesService:AccessibilityService(){
 private var lastSave=0L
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
