import { Component, OnInit, inject, signal } from '@angular/core';

import { AdministracionService, Rol, Usuario } from '../administracion.service';
import { AuthService } from '../auth.service';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent } from '../ui/ui';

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
  readonly cargando = signal(true);
  readonly error = signal<string | null>(null);
  readonly mensaje = signal<string | null>(null);

  ngOnInit(): void {
    this.servicio.permisos().subscribe({
      next: (respuesta) => this.catalogo.set(respuesta),
      error: () => this.error.set('No se pudo cargar el catálogo de permisos.'),
    });
    this.servicio.roles().subscribe({
      next: (respuesta) => {
        this.roles.set(respuesta);
        this.seleccion.set(
          Object.fromEntries(respuesta.map((rol) => [rol.id, [...rol.permisos]])),
        );
        this.cargando.set(false);
      },
      error: () => {
        this.error.set('No se pudieron cargar los roles.');
        this.cargando.set(false);
      },
    });
    this.servicio.usuarios().subscribe({
      next: (respuesta) => this.usuarios.set(respuesta),
      error: () => this.error.set('No se pudieron cargar los usuarios.'),
    });
  }

  tiene(rol: Rol, permiso: string): boolean {
    return this.seleccion()[rol.id]?.includes(permiso) ?? false;
  }

  alternar(rol: Rol, permiso: string, evento: Event): void {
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
    const permisos = this.seleccion()[rol.id] ?? [];
    this.servicio.cambiarPermisos(rol.id, permisos).subscribe({
      next: (actualizado) => {
        this.roles.update((actual) =>
          actual.map((existente) => (existente.id === actualizado.id ? actualizado : existente)),
        );
        this.error.set(null);
        this.mensaje.set(
          `Permisos de «${actualizado.nombre}» guardados. Los permisos afectan a la próxima sesión (re-login).`,
        );
      },
      error: () => this.error.set('No se pudieron guardar los permisos del rol.'),
    });
  }
}
