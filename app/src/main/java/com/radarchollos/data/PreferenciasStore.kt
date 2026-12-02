package com.radarchollos.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Almacén clave-valor mínimo, sin tipos de Android en la firma, para poder probar [Almacen] en JVM.
 * Los sets devueltos son siempre copias (modificarlos no altera lo guardado).
 */
interface PreferenciasStore {
    fun getString(clave: String, def: String?): String?
    fun getInt(clave: String, def: Int): Int
    fun getLong(clave: String, def: Long): Long
    fun getFloat(clave: String, def: Float): Float
    fun getBoolean(clave: String, def: Boolean): Boolean
    fun getStringSet(clave: String, def: Set<String>?): Set<String>?
    fun contains(clave: String): Boolean

    /** Aplica todos los cambios del bloque de una vez; las lecturas posteriores ya los ven. */
    fun editar(bloque: Editor.() -> Unit)

    interface Editor {
        fun putString(clave: String, v: String?): Editor
        fun putInt(clave: String, v: Int): Editor
        fun putLong(clave: String, v: Long): Editor
        fun putFloat(clave: String, v: Float): Editor
        fun putBoolean(clave: String, v: Boolean): Editor
        fun putStringSet(clave: String, v: Set<String>?): Editor
        fun remove(clave: String): Editor
    }
}

/** Implementación sobre SharedPreferences (fichero "radar" por defecto, el histórico). */
class AndroidPrefsStore(ctx: Context, nombre: String = "radar") : PreferenciasStore {
    private val p: SharedPreferences = ctx.getSharedPreferences(nombre, Context.MODE_PRIVATE)

    override fun getString(clave: String, def: String?): String? = p.getString(clave, def)
    override fun getInt(clave: String, def: Int): Int = p.getInt(clave, def)
    override fun getLong(clave: String, def: Long): Long = p.getLong(clave, def)
    override fun getFloat(clave: String, def: Float): Float = p.getFloat(clave, def)
    override fun getBoolean(clave: String, def: Boolean): Boolean = p.getBoolean(clave, def)
    override fun getStringSet(clave: String, def: Set<String>?): Set<String>? =
        p.getStringSet(clave, def)?.toSet()
    override fun contains(clave: String): Boolean = p.contains(clave)

    override fun editar(bloque: PreferenciasStore.Editor.() -> Unit) {
        val e = p.edit()
        val editor = object : PreferenciasStore.Editor {
            override fun putString(clave: String, v: String?) = apply { e.putString(clave, v) }
            override fun putInt(clave: String, v: Int) = apply { e.putInt(clave, v) }
            override fun putLong(clave: String, v: Long) = apply { e.putLong(clave, v) }
            override fun putFloat(clave: String, v: Float) = apply { e.putFloat(clave, v) }
            override fun putBoolean(clave: String, v: Boolean) = apply { e.putBoolean(clave, v) }
            override fun putStringSet(clave: String, v: Set<String>?) = apply { e.putStringSet(clave, v?.toSet()) }
            override fun remove(clave: String) = apply { e.remove(clave) }
        }
        editor.bloque()
        e.apply()
    }
}
