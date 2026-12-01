package pro.irenica.glass.navigation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import pro.irenica.glass.shared.navigation.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object NavigationRoutePlanner {
 fun plan(context:Context,target:NavigationTarget):NavigationRoute? {
  if(ContextCompat.checkSelfPermission(context,Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)return null
  val manager=context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
  val start=listOf(LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER).mapNotNull{runCatching{manager.getLastKnownLocation(it)}.getOrNull()}.maxByOrNull{it.time}?:return null
  val url="https://router.project-osrm.org/route/v1/driving/${start.longitude},${start.latitude};${target.longitude},${target.latitude}?steps=true&overview=false"
  val connection=(URL(url).openConnection() as HttpURLConnection).apply{connectTimeout=10_000;readTimeout=15_000;setRequestProperty("User-Agent","GlassMate/1.0")}
  return try { if(connection.responseCode !in 200..299)return null; val root=JSONObject(connection.inputStream.bufferedReader().use{it.readText()}); if(root.optString("code")!="Ok")return null
   val route=root.getJSONArray("routes").getJSONObject(0); val stepsJson=route.getJSONArray("legs").getJSONObject(0).getJSONArray("steps"); val steps=Array(stepsJson.length()){i->
    val s=stepsJson.getJSONObject(i);val maneuver=s.getJSONObject("maneuver");val type=maneuver.optString("type","continue");val modifier=maneuver.optString("modifier","");val point=maneuver.getJSONArray("location")
    NavigationStep((type.replace('_',' ')+" "+modifier).trim(),s.optString("name",""),s.optDouble("distance"),s.optDouble("duration"),type,modifier,point.getDouble(1),point.getDouble(0))
   }
   NavigationRoute(target,steps,route.optDouble("distance"),route.optDouble("duration"),System.currentTimeMillis())
  } finally { connection.disconnect() }
 }
}
