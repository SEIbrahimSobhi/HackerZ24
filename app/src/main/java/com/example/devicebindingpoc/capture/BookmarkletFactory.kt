package com.example.devicebindingpoc.capture

/** Same bookmarklet as original, plus optional token header + Private Network Access friendly. */
object BookmarkletFactory {

    fun extractorSnippet(port: Int, token: String?, startUrl: String): String {
        val tokenHeader = token?.let { ",headers:{'Content-Type':'application/json','X-Z24-Token':'$it'}" }.orEmpty()
        // javascript: URL; keep it one line.
        return "javascript:(function(){var c=document.cookie;" +
            "var m=(c.match(/(?:^|;\\s*)mdk=([^;]*)/)||[])[1]||localStorage.getItem('met_device_key')||'';" +
            "var d=(c.match(/(?:^|;\\s*)device_id=([^;]*)/)||[])[1]||'';" +
            "var out=JSON.stringify({device_id:d,device_key:m,user_agent:navigator.userAgent,cookies:c});" +
            "if(navigator.clipboard&&navigator.clipboard.writeText){navigator.clipboard.writeText(out).catch(function(){});}" +
            "fetch('http://127.0.0.1:$port/save',{method:'POST'$tokenHeader,body:out}).catch(function(){});" +
            "prompt('Z24',out);})();"
    }

    const val NAME = "Z24_Extractor"
}
