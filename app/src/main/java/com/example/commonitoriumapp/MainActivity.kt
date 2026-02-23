package com.example.commonitoriumapp

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import com.example.commonitoriumapp.ui.theme.CommonitoriumAppTheme
import java.util.Calendar

data class Medicamento(val id: Int, val nombre: String, val dosis: String, val hora: String, var tomado: Boolean = false)
data class Usuario(val nombre: String, val colorInt: Int)

class MainActivity : ComponentActivity() {

    private lateinit var sharedPreferences: SharedPreferences

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        sharedPreferences = getSharedPreferences("usuarios_datos", Context.MODE_PRIVATE)
        crearCanalNotificaciones(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.requestPermissions(this, arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
        }

        enableEdgeToEdge()
        setContent {
            CommonitoriumAppTheme {
                val context = LocalContext.current
                var pantallaActual by remember { mutableStateOf("login") }

                val listaUsuarios = remember {
                    mutableStateListOf<Usuario>().apply { addAll(cargarUsuariosManual()) }
                }

                val listaMedicamentos = remember { mutableStateListOf<Medicamento>() }
                var usuarioActual by remember { mutableStateOf<Usuario?>(null) }
                var menuExpandido by remember { mutableStateOf(false) }
                var medicamentoAEditar by remember { mutableStateOf<Medicamento?>(null) }

                BackHandler(enabled = pantallaActual != "login") {
                    if (pantallaActual == "formulario") {
                        pantallaActual = "lista"
                        medicamentoAEditar = null
                    } else {
                        pantallaActual = "login"
                        usuarioActual = null
                    }
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    topBar = {
                        if (pantallaActual != "login") {
                            CenterAlignedTopAppBar(
                                title = { Text(if(pantallaActual == "lista") "Hola, ${usuarioActual?.nombre}" else "Commonitorium", fontWeight = FontWeight.Bold) },
                                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                actions = {
                                    IconButton(onClick = { menuExpandido = true }) { Icon(Icons.Default.MoreVert, "Menú") }
                                    DropdownMenu(expanded = menuExpandido, onDismissRequest = { menuExpandido = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Cerrar Sesión") },
                                            onClick = { pantallaActual = "login"; usuarioActual = null; menuExpandido = false },
                                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.ExitToApp, null) }
                                        )
                                    }
                                },
                                navigationIcon = {
                                    if (pantallaActual != "lista") {
                                        IconButton(onClick = { pantallaActual = "lista"; medicamentoAEditar = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                                    }
                                }
                            )
                        }
                    },
                    floatingActionButton = {
                        if (pantallaActual == "lista") {
                            FloatingActionButton(onClick = { medicamentoAEditar = null; pantallaActual = "formulario" }) {
                                Icon(Icons.Default.Add, "Agregar")
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
                        when (pantallaActual) {
                            "login" -> PantallaLoginGlobal(
                                usuariosExistentes = listaUsuarios,
                                onLogin = { usr -> usuarioActual = usr; pantallaActual = "lista" },
                                onCrearUsuario = { nom ->
                                    val nuevo = Usuario(nom, Color((0xFF000000..0xFFFFFFFF).random()).toArgb())
                                    listaUsuarios.add(nuevo)
                                    guardarUsuariosManual(listaUsuarios)
                                    usuarioActual = nuevo
                                    pantallaActual = "lista"
                                },
                                onEliminarUsuario = { usr ->
                                    eliminarUsuarioManual(usr, listaUsuarios)
                                }
                            )
                            "lista" -> PantallaLista(
                                medicamentos = listaMedicamentos,
                                onEliminar = { med -> listaMedicamentos.remove(med) },
                                onEditar = { med -> medicamentoAEditar = med; pantallaActual = "formulario" }
                            )
                            "formulario" -> PantallaFormulario(
                                medicamentoInicial = medicamentoAEditar,
                                onGuardar = { nuevoMed ->
                                    val index = listaMedicamentos.indexOfFirst { it.id == nuevoMed.id }
                                    if (index != -1) listaMedicamentos[index] = nuevoMed
                                    else listaMedicamentos.add(nuevoMed)
                                    programarAlarmaRobusta(context, nuevoMed)
                                    pantallaActual = "lista"
                                    medicamentoAEditar = null
                                },
                                onCancelar = { pantallaActual = "lista"; medicamentoAEditar = null }
                            )
                        }
                    }
                }
            }
        }
    }

    // --- FUNCIONES DE PERSISTENCIA ---
    private fun guardarUsuariosManual(usuarios: List<Usuario>) {
        val set = usuarios.map { "${it.nombre}|${it.colorInt}" }.toSet()
        sharedPreferences.edit().putStringSet("usuarios_set", set).apply()
    }

    private fun cargarUsuariosManual(): List<Usuario> {
        val set = sharedPreferences.getStringSet("usuarios_set", null) ?: return emptyList()
        return set.map {
            val partes = it.split("|")
            Usuario(partes[0], partes[1].toInt())
        }
    }

    private fun eliminarUsuarioManual(usuario: Usuario, lista: MutableList<Usuario>) {
        lista.remove(usuario)
        guardarUsuariosManual(lista)
    }
}

// --- PANTALLAS ---

@Composable
fun PantallaLoginGlobal(
    usuariosExistentes: List<Usuario>,
    onLogin: (Usuario) -> Unit,
    onCrearUsuario: (String) -> Unit,
    onEliminarUsuario: (Usuario) -> Unit
) {
    var nuevoNombre by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(modifier = Modifier.height(40.dp))
        Text("Commonitorium", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(48.dp))
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
            Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Crear Nuevo Perfil", fontWeight = FontWeight.Bold)
                OutlinedTextField(value = nuevoNombre, onValueChange = { nuevoNombre = it }, label = { Text("Tu nombre") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Button(onClick = { if(nuevoNombre.isNotBlank()) { onCrearUsuario(nuevoNombre); nuevoNombre = "" } }, modifier = Modifier.fillMaxWidth().padding(top=12.dp)) { Text("Empezar") }
            }
        }
        if (usuariosExistentes.isNotEmpty()) {
            Spacer(modifier = Modifier.height(32.dp))
            Text("Perfiles Recientes", style = MaterialTheme.typography.titleMedium)
            usuariosExistentes.forEach { usuario ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onLogin(usuario) },
                    colors = CardDefaults.cardColors(containerColor = Color(usuario.colorInt).copy(alpha = 0.1f))
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(modifier = Modifier.size(40.dp), shape = CircleShape, color = Color(usuario.colorInt)) {}
                        Spacer(modifier = Modifier.width(16.dp))
                        Text(usuario.nombre, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))

                        IconButton(onClick = { onEliminarUsuario(usuario) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Borrar", tint = Color.Red.copy(alpha = 0.6f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PantallaLista(medicamentos: MutableList<Medicamento>, onEliminar: (Medicamento) -> Unit, onEditar: (Medicamento) -> Unit) {
    val total = medicamentos.size
    val tomados = medicamentos.count { it.tomado }
    val progreso = if (total > 0) tomados.toFloat() / total else 0f

    Column(modifier = Modifier.fillMaxSize()) {
        Card(modifier = Modifier.fillMaxWidth().padding(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(20.dp)) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Progreso de hoy", fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(progress = { progreso }, modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape))
                Text("$tomados de $total tomados", modifier = Modifier.align(Alignment.End), style = MaterialTheme.typography.labelSmall)
            }
        }
        LazyColumn(modifier = Modifier.padding(horizontal = 16.dp)) {
            items(medicamentos) { med ->
                Card(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), shape = RoundedCornerShape(16.dp)) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(med.nombre, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("${med.dosis} • ${med.hora}")
                        }
                        IconButton(onClick = { onEditar(med) }) { Icon(Icons.Default.Edit, "Editar", tint = MaterialTheme.colorScheme.primary) }
                        IconButton(onClick = { onEliminar(med) }) { Icon(Icons.Default.Delete, "Borrar", tint = Color.Red) }
                        Checkbox(checked = med.tomado, onCheckedChange = { isChecked ->
                            val idx = medicamentos.indexOf(med)
                            medicamentos[idx] = med.copy(tomado = isChecked)
                        })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaFormulario(medicamentoInicial: Medicamento?, onGuardar: (Medicamento) -> Unit, onCancelar: () -> Unit) {
    var nombre by remember { mutableStateOf(medicamentoInicial?.nombre ?: "") }
    var dosis by remember { mutableStateOf(medicamentoInicial?.dosis ?: "") }
    var hora by remember { mutableStateOf(medicamentoInicial?.hora ?: "") }
    val context = LocalContext.current
    val calendar = Calendar.getInstance()
    val timePicker = android.app.TimePickerDialog(context, { _, h, m ->
        val ampm = if(h < 12) "AM" else "PM"
        val h12 = if(h % 12 == 0) 12 else h % 12
        hora = String.format("%02d:%02d %s", h12, m, ampm)
    }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), false)

    Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(if(medicamentoInicial == null) "Añadir Medicamento" else "Editar", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(value = nombre, onValueChange = { nombre = it }, label = { Text("Nombre") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = dosis, onValueChange = { dosis = it }, label = { Text("Dosis") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = hora, onValueChange = {}, label = { Text("Hora") }, modifier = Modifier.fillMaxWidth().clickable { timePicker.show() }, enabled = false, trailingIcon = { Icon(Icons.Default.Notifications, null) })
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { if (nombre.isNotBlank() && hora.isNotBlank()) onGuardar(Medicamento(medicamentoInicial?.id ?: (0..9999).random(), nombre, dosis, hora, medicamentoInicial?.tomado ?: false)) }, modifier = Modifier.weight(1f)) { Text("Guardar") }
            TextButton(onClick = onCancelar, modifier = Modifier.weight(1f)) { Text("Cancelar") }
        }
    }
}

fun crearCanalNotificaciones(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val canal = NotificationChannel("CANAL_MEDICINAS", "Recordatorios", NotificationManager.IMPORTANCE_HIGH)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(canal)
    }
}

fun programarAlarmaRobusta(context: Context, medicamento: Medicamento) {
    try {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmaReceiver::class.java).apply {
            putExtra("NOMBRE", medicamento.nombre)
            putExtra("DOSIS", medicamento.dosis)
        }
        val pendingIntent = PendingIntent.getBroadcast(context, medicamento.id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val partes = medicamento.hora.split(":", " ")
        if (partes.size >= 3) {
            var h = partes[0].toInt(); val m = partes[1].toInt(); val ampm = partes[2]
            if (ampm == "PM" && h < 12) h += 12 else if (ampm == "AM" && h == 12) h = 0

            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0)
            }
            if (cal.before(Calendar.getInstance())) cal.add(Calendar.DAY_OF_YEAR, 1)

            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
            Toast.makeText(context, "Alarma lista para ${medicamento.hora}", Toast.LENGTH_SHORT).show()
        }
    } catch (e: Exception) { e.printStackTrace() }
}

class AlarmaReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val n = intent.getStringExtra("NOMBRE") ?: "Medicina"; val d = intent.getStringExtra("DOSIS") ?: ""
        val builder = NotificationCompat.Builder(context, "CANAL_MEDICINAS")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("¡Hora de tu medicina!")
            .setContentText("Toma: $n ($d)")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(System.currentTimeMillis().toInt(), builder.build())
    }
}