package com.pocketwormhole.android

import kotlin.math.abs

fun main() {
    var checks = 0
    fun near(actual: Float, expected: Float) {
        check(abs(actual-expected)<0.002f) { "$actual != $expected" }
        checks++
    }
    // Portrait/tall and broad hulls, various lower display sizes and scales.
    for ((w,h) in listOf(180f to 480f, 540f to 240f, 370f to 370f)) {
        for ((dw,dh) in listOf(1080f to 1080f, 720f to 720f, 1280f to 720f)) {
            val s = minOf(dw*.986f/h,dh*.82f/w)
            val sx=875f; val sy=360f; val cx=dw/2; val cy=dh*.52f
            val m=EnemyDeckTransform(sx,sy,cx,cy,s).values()
            fun map(x:Float,y:Float)=Pair(m[0]*x+m[1]*y+m[2],m[3]*x+m[4]*y+m[5])
            fun inverse(x:Float,y:Float):Pair<Float,Float> {
                val det=m[0]*m[4]-m[1]*m[3]
                return Pair((m[4]*(x-m[2])-m[1]*(y-m[5]))/det,
                    (-m[3]*(x-m[2])+m[0]*(y-m[5]))/det)
            }
            val bow=map(sx,sy-h/2)
            near(bow.first,cx-h*s/2); near(bow.second,cy)
            // All room centres, corners and beam endpoints outside the hull
            // must invert to the original engine coordinates without clamping.
            for(dx in listOf(-w,-w/2,0f,w/2,w)) for(dy in listOf(-h,-h/2,0f,h/2,h)) {
                val p=map(sx+dx,sy+dy)
                val q=inverse(p.first,p.second)
                near(q.first,sx+dx); near(q.second,sy+dy)
            }
            // A screen-right beam drag is positive engine Y after the turn.
            val a=inverse(cx,cy); val b=inverse(cx+100,cy)
            near(b.first-a.first,0f); near(b.second-a.second,100/s)
            val up=inverse(cx,cy-100)
            near(up.first-a.first,100/s); near(up.second-a.second,0f)
        }
    }
    println("PASS: $checks enemy orientation, room round-trip and beam-direction assertions")
}
