package ir.hamrah.app

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.HiltAndroidApp
import ir.hamrah.core.designsystem.*

@HiltAndroidApp
class HamrahApp : Application()

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HamrahTheme {
                Surface(Modifier.fillMaxSize()) {
                    if (BuildConfig.DEBUG) {
                        PreviewMenu()
                    } else {
                        ir.hamrah.feature.auth.AuthRoute()
                    }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun PreviewMenu() {
    var selected by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = selected.isNotEmpty()) { selected = "" }
    when (selected) {
        "auth" -> ir.hamrah.feature.auth.AuthRoute()
        "profile" -> ir.hamrah.feature.profile.ProfileRoute()
        "settings" -> ir.hamrah.feature.settings.SettingsRoute()
        "home" -> ir.hamrah.feature.home.HomeRoute()
        "restaurant" -> ir.hamrah.feature.restaurant.RestaurantRoute()
        "food" -> ir.hamrah.feature.food.FoodRoute()
        "search" -> ir.hamrah.feature.search.SearchRoute()
        "cart" -> ir.hamrah.feature.cart.CartRoute()
        "wallet" -> ir.hamrah.feature.wallet.WalletRoute()
        "notification" -> ir.hamrah.feature.notification.NotificationRoute()
        "ride" -> ir.hamrah.feature.ride.RideRoute()
        else -> Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(Space.page),
            verticalArrangement = Arrangement.spacedBy(Space.gap)
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
            Text(stringResource(R.string.preview))
            listOf(
                "auth" to ir.hamrah.feature.auth.R.string.auth_title,
                "profile" to ir.hamrah.feature.profile.R.string.profile_title,
                "settings" to ir.hamrah.feature.settings.R.string.settings_title,
                "home" to ir.hamrah.feature.home.R.string.home_title,
                "restaurant" to ir.hamrah.feature.restaurant.R.string.restaurant_title,
                "food" to ir.hamrah.feature.food.R.string.food_title,
                "search" to ir.hamrah.feature.search.R.string.search_title,
                "cart" to ir.hamrah.feature.cart.R.string.cart_title,
                "wallet" to ir.hamrah.feature.wallet.R.string.wallet_title,
                "notification" to ir.hamrah.feature.notification.R.string.notification_title,
                "ride" to ir.hamrah.feature.ride.R.string.ride_title,
            ).forEach { (route, title) ->
                OutlinedButton(onClick = { selected = route }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(title))
                }
            }
        }
    }
}
