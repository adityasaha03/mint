package dev.mint.mobile

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.widget.RemoteViews

/** Keep sensitive data out of launcher snapshots, even when the ledger is unlocked. */
class MintWidget:AppWidgetProvider(){
    override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray){
        val views=RemoteViews(context.packageName,R.layout.mint_widget)
        for((id,action) in listOf(R.id.expense to "expense",R.id.income to "income",R.id.transfer to "transfer",
            R.id.recent to "recent",R.id.overview to "overview",R.id.accounts to "accounts")){
            val intent=Intent(context,MainActivity::class.java).setAction("dev.mint.$action")
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            views.setOnClickPendingIntent(id,PendingIntent.getActivity(context,id,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        manager.updateAppWidget(ids,views)
    }
}
