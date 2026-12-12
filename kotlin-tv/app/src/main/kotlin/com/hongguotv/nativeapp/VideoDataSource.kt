// SPDX-License-Identifier: GPL-3.0-only
package com.hongguotv.nativeapp

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import com.hongguotv.core.RemoteVideo

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class VideoDataSource(private val video: RemoteVideo): BaseDataSource(true) {
    private var position=0L
    private var remaining=0L
    private var buffer=byteArrayOf()
    private var offset=0
    private var opened=false
    private var uri: Uri?=null
    /**
     * Timing for the first read of an episode.
     *
     * Everything before `Playback ready` used to be one number, so the cost of decrypting the
     * first chunk and the cost of building a decoder could not be told apart. This splits it:
     * the first read is the chunk plus its AES work, and whatever remains until ready is the
     * decoder.
     */
    private var firstRead=true
    override fun open(spec: DataSpec): Long {
        transferInitializing(spec); uri=spec.uri; position=spec.position
        if(position>video.total) throw java.io.IOException("读取位置超出视频长度")
        remaining=if(spec.length==C.LENGTH_UNSET.toLong()) video.total-position else minOf(spec.length,video.total-position)
        buffer=byteArrayOf(); offset=0; opened=true; transferStarted(spec); return remaining
    }
    override fun read(target: ByteArray,targetOffset: Int,length: Int): Int {
        if(length==0) return 0
        if(remaining==0L) return C.RESULT_END_OF_INPUT
        val timing=firstRead
        val startedAt=if(timing) android.os.SystemClock.elapsedRealtime() else 0L
        if(offset>=buffer.size) {
            buffer=video.read(position,minOf(512*1024L,remaining).toInt()); offset=0
        }
        if(timing) {
            firstRead=false
            android.util.Log.i("HongguoTV","VideoDataSource first read pos=$position bytes=${buffer.size} tookMs=${android.os.SystemClock.elapsedRealtime()-startedAt}")
        }
        if(buffer.isEmpty()) throw java.io.EOFException("视频分段意外结束")
        // The bytes still to come are a file size, not a buffer size: a file of more than 2 GB
        // turned into a negative Int here, and the copy then ran off the end of the buffer.
        val count=minOf(length.toLong(),(buffer.size-offset).toLong(),remaining).toInt()
        buffer.copyInto(target,targetOffset,offset,offset+count); offset+=count; position+=count; remaining-=count; bytesTransferred(count); return count
    }
    override fun getUri()=uri
    override fun close() { buffer=byteArrayOf(); uri=null; if(opened) { opened=false; transferEnded() } }
}
