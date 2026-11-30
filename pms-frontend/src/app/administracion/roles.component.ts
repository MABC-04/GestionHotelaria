import { Component, OnInit, inject, signal } from '@angular/core';

import { AdministracionService, CrearUsuario, Rol, Usuario } from '../administracion.service';
import { AuthService } from '../auth.service';
import { mensajeErrorApi } from '../error-api';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent } from '../ui/ui';

const USUARIO_SISTEMA_ID = '00000000-0000-0000-0000-000000000803';

interface EdicionUsuario {
  nombreUsuario: string;
  correo: string;
  rolId: string;
}

@Component({
  selector: 'app-roles',
  imports: [EncabezadoPaginaComponent, AvisoComponent, EstadoVacioComponent],
  templateUrl: './roles.component.html',
  styleUrl: './roles.component.css',
})
export class RolesComponent implements OnInit {
  private readonly servicio = inject(AdministracionService);
  readonly auth = inject(AuthService);

  readonly roles = signal<Rol[]>([]);
  readonly usuarios = signal<Usuario[]>([]);
  readonly catalogo = signal<string[]>([]);
  readonly seleccion = signal<Record<string, string[]>>({});
  readonly ediciones = signal<Record<string, EdicionUsuario>>({});
  readonly nuevo = signal<CrearUsuario>({
    nombreUsuario: '',
    correo: '',
    rolId: '',
    contrasenaInicial: '',
  });
  readonly cargando = signal(true);
  readonly enviando = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly mensaje = signal<string | null>(null);

  ngOnInit(): void {
    this.servicio.permisos().subscribe({
      next: (respuesta) => this.catalogo.set(respuesta),
      error: (error) => this.error.set(mensajeErrorApi(error, 'No se pudo cargar el catálogo de permisos.')),
    });
    this.servicio.roles().subscribe({
      next: (respuesta) => {
        this.roles.set(respuesta);
        this.seleccion.set(Object.fromEntries(respuesta.map((rol) => [rol.id, [...rol.permisos]])));
        this.nuevo.update((actual) => ({ ...actual, rolId: actual.rolId || this.rolesAsignables()[0]?.id || '' }));
        this.cargando.set(false);
      },
      error: (error) => {
        this.error.set(mensajeErrorApi(error, 'No se pudieron cargar los roles.'));
        this.cargando.set(false);
      },
    });
    this.servicio.usuarios().subscribe({
      next: (respuesta) => {
        this.usuarios.set(respuesta);
        this.ediciones.set(Object.fromEntries(respuesta.map((usuario) => [
          usuario.id,
          { nombreUsuario: usuario.nombreUsuario, correo: usuario.correo, rolId: usuario.rolId },
        ])));
      },
      error: (error) => this.error.set(mensajeErrorApi(error, 'No se pudieron cargar los usuarios.')),
    });
  }

  tiene(rol: Rol, permiso: string): boolean {
    return this.seleccion()[rol.id]?.includes(permiso) ?? false;
  }

  puedeGestionarPermiso(permiso: string): boolean {
    return this.auth.tienePermiso(permiso);
  }

  rolesAsignables(): Rol[] {
    return this.roles().filter((rol) =>
      rol.nombre !== 'SISTEMA' && rol.permisos.every((permiso) => this.auth.tienePermiso(permiso)),
    );
  }

  esRolAsignable(rolId: string): boolean {
    return this.rolesAsignables().some((rol) => rol.id === rolId);
  }

  alternar(rol: Rol, permiso: string, evento: Event): void {
    if (!this.puedeGestionarPermiso(permiso)) return;
    const marcado = (evento.target as HTMLInputElement).checked;
    this.seleccion.update((actual) => {
      const permisos = actual[rol.id] ?? [];
      const siguientes = marcado
        ? [...new Set([...permisos, permiso])]
        : permisos.filter((existente) => existente !== permiso);
      return { ...actual, [rol.id]: siguientes };
    });
  }

  guardar(rol: Rol): void {
    if (this.enviando()) return;
    const originalesNoGestionables = rol.permisos.filter((permiso) => !this.puedeGestionarPermiso(permiso));
    const gestionables = (this.seleccion()[rol.id] ?? []).filter((permiso) => this.puedeGestionarPermiso(permiso));
    this.iniciarEnvio(`rol-${rol.id}`);
    this.servicio.cambiarPermisos(rol.id, [...new Set([...originalesNoGestionables, ...gestionables])]).subscribe({
      next: (actualizado) => {
        this.roles.update((actual) => actual.map((item) => item.id === actualizado.id ? actualizado : item));
        this.seleccion.update((actual) => ({ ...actual, [actualizado.id]: [...actualizado.permisos] }));
        this.finalizar(`Permisos de «${actualizado.nombre}» guardados.`);
      },
      error: (error) => this.fallar(error, 'No se pudieron guardar los permisos del rol.'),
    });
  }

  cambiarNuevo(campo: keyof CrearUsuario, evento: Event): void {
    const valor = (evento.target as HTMLInputElement | HTMLSelectElement).value;
    this.nuevo.update((actual) => ({ ...actual, [campo]: valor }));
  }

  crear(): void {
    if (this.enviando()) return;
    const datos = this.nuevo();
    if (!datos.nombreUsuario.trim() || !datos.correo.trim() || !datos.rolId || datos.contrasenaInicial.length < 10) {
      this.error.set('Completa nombre, correo y rol; la contraseña inicial debe tener al menos 10 caracteres.');
      return;
    }
    if (!this.esRolAsignable(datos.rolId)) {
      this.error.set('No puedes asignar un rol con permisos que no posees.');
      return;
    }
    this.iniciarEnvio('crear');
    this.servicio.crearUsuario({ ...datos, nombreUsuario: datos.nombreUsuario.trim(), correo: datos.correo.trim() }).subscribe({
      next: (usuario) => {
        this.usuarios.update((actual) => [...actual, usuario]);
        this.ediciones.update((actual) => ({
          ...actual,
          [usuario.id]: { nombreUsuario: usuario.nombreUsuario, correo: usuario.correo, rolId: usuario.rolId },
        }));
        this.nuevo.set({ nombreUsuario: '', correo: '', rolId: this.rolesAsignables()[0]?.id ?? '', contrasenaInicial: '' });
        this.finalizar(`Usuario «${usuario.nombreUsuario}» creado.`);
      },
      error: (error) => {
        this.nuevo.update((actual) => ({ ...actual, contrasenaInicial: '' }));
        this.fallar(error, 'No se pudo crear el usuario.');
      },
    });
  }

  cambiarEdicion(id: string, campo: keyof EdicionUsuario, evento: Event): void {
    const valor = (evento.target as HTMLInputElement | HTMLSelectElement).value;
    this.ediciones.update((actual) => ({ ...actual, [id]: { ...actual[id], [campo]: valor } }));
  }

  guardarUsuario(usuario: Usuario): void {
    if (this.enviando() || this.esSistema(usuario)) return;
    const edicion = this.ediciones()[usuario.id];
    if (!edicion?.nombreUsuario.trim() || !edicion.correo.trim()) {
      this.error.set('El nombre y el correo son obligatorios.');
      return;
    }
    this.iniciarEnvio(`usuario-${usuario.id}`);
    this.servicio.actualizarUsuario(usuario.id, {
      nombreUsuario: edicion.nombreUsuario.trim(),
      correo: edicion.correo.trim(),
    }).subscribe({
      next: (actualizado) => {
        this.actualizarUsuarioLocal(actualizado);
        this.finalizar(`Usuario «${actualizado.nombreUsuario}» actualizado.`);
      },
      error: (error) => this.fallar(error, 'No se pudo actualizar el usuario.'),
    });
  }

  asignarRol(usuario: Usuario): void {
    if (this.enviando() || this.esSistema(usuario)) return;
    const rolId = this.ediciones()[usuario.id]?.rolId;
    if (!rolId || !this.esRolAsignable(rolId)) {
      this.error.set('No puedes asignar un rol con permisos que no posees.');
      return;
    }
    this.iniciarEnvio(`rol-usuario-${usuario.id}`);
    this.servicio.asignarRol(usuario.id, rolId).subscribe({
      next: (actualizado) => {
        this.actualizarUsuarioLocal(actualizado);
        this.finalizar(`Rol de «${actualizado.nombreUsuario}» actualizado.`);
      },
      error: (error) => this.fallar(error, 'No se pudo asignar el rol.'),
    });
  }

  cambiarEstado(usuario: Usuario): void {
    if (this.enviando() || this.esSistema(usuario)) return;
    this.iniciarEnvio(`estado-${usuario.id}`);
    this.servicio.cambiarEstado(usuario.id, !usuario.activo).subscribe({
      next: (actualizado) => {
        this.actualizarUsuarioLocal(actualizado);
        this.finalizar(`Usuario «${actualizado.nombreUsuario}» ${actualizado.activo ? 'activado' : 'desactivado'}.`);
      },
      error: (error) => this.fallar(error, 'No se pudo cambiar el estado del usuario.'),
    });
  }

  esSistema(usuario: Usuario): boolean {
    return usuario.id === USUARIO_SISTEMA_ID;
  }

  private actualizarUsuarioLocal(usuario: Usuario): void {
    this.usuarios.update((actual) => actual.map((item) => item.id === usuario.id ? usuario : item));
    this.ediciones.update((actual) => ({
      ...actual,
      [usuario.id]: { nombreUsuario: usuario.nombreUsuario, correo: usuario.correo, rolId: usuario.rolId },
    }));
  }

  private iniciarEnvio(clave: string): void {
    this.enviando.set(clave);
    this.error.set(null);
    this.mensaje.set(null);
  }

  private finalizar(mensaje: string): void {
    this.enviando.set(null);
    this.mensaje.set(mensaje);
    this.auth.refrescarSesion().subscribe({ error: () => undefined });
  }

  private fallar(error: unknown, alternativa: string): void {
    this.enviando.set(null);
    this.error.set(mensajeErrorApi(error, alternativa));
  }
}
