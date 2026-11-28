import { Component, inject, signal } from '@angular/core';
import { Router } from '@angular/router';

import { AuthService } from '../auth.service';
import { AvisoComponent, EncabezadoPaginaComponent } from '../ui/ui';

@Component({
  selector: 'app-login',
  imports: [EncabezadoPaginaComponent, AvisoComponent],
  template: `
    <div class="panel">
      <app-encabezado-pagina
        etiqueta="Acceso"
        titulo="Iniciar sesión"
        subtitulo="Los permisos del usuario se leen de la base de datos."
      />
      <form class="formulario" (submit)="entrar(); $event.preventDefault()">
        <label class="campo">
          <span>Usuario</span>
          <input [value]="nombre()" (input)="cambiarNombre($event)" autocomplete="username" />
        </label>
        <label class="campo">
          <span>Contraseña</span>
          <input type="password" [value]="clave()" (input)="cambiarClave($event)" autocomplete="current-password" />
        </label>
        <button class="boton" type="submit">Entrar</button>
      </form>
      @if (error(); as mensaje) {
        <app-aviso tipo="error">{{ mensaje }}</app-aviso>
      }
      <p class="pista">Prueba con <code>gerente</code> / <code>gerente123</code>.</p>
    </div>
  `,
  styles: `
    .formulario { display: grid; gap: 14px; max-width: 360px; }
    .pista { margin-top: 18px; color: var(--tenue); font-size: 0.85rem; }
  `,
})
export class LoginComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  readonly nombre = signal('gerente');
  readonly clave = signal('gerente123');
  readonly error = signal<string | null>(null);

  cambiarNombre(evento: Event): void {
    this.nombre.set((evento.target as HTMLInputElement).value);
  }

  cambiarClave(evento: Event): void {
    this.clave.set((evento.target as HTMLInputElement).value);
  }

  entrar(): void {
    this.error.set(null);
    this.auth.login(this.nombre(), this.clave()).subscribe({
      next: () => this.router.navigate(['/reservas']),
      error: () => this.error.set('Credenciales incorrectas o usuario inactivo.'),
    });
  }
}
