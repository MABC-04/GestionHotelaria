import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { AbstractControl, ReactiveFormsModule, ValidationErrors, Validators, FormBuilder } from '@angular/forms';

import { AuthService } from '../auth.service';
import { mensajeErrorApi } from '../error-api';
import { GuardarTarifa, Tarifa, TarifaService } from '../tarifa.service';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent } from '../ui/ui';

const PLANES = [
  { valor: 'SOLO_HABITACION', etiqueta: 'Solo habitación' },
  { valor: 'DESAYUNO', etiqueta: 'Desayuno' },
  { valor: 'MEDIA_PENSION', etiqueta: 'Media pensión' },
];

function textoRequerido(control: AbstractControl): ValidationErrors | null {
  return String(control.value ?? '').trim() ? null : { requerido: true };
}

function coherenciaTarifa(control: AbstractControl): ValidationErrors | null {
  const inicio = String(control.get('vigenciaInicio')?.value ?? '');
  const fin = String(control.get('vigenciaFin')?.value ?? '');
  const minima = Number(control.get('estanciaMinima')?.value);
  const maxima = Number(control.get('estanciaMaxima')?.value);
  const errores: ValidationErrors = {};
  if (inicio && fin && inicio > fin) errores['vigencia'] = true;
  if (Number.isFinite(minima) && Number.isFinite(maxima) && maxima !== 0 && maxima < minima) {
    errores['estancia'] = true;
  }
  return Object.keys(errores).length ? errores : null;
}

@Component({
  selector: 'app-tarifas',
  imports: [ReactiveFormsModule, EncabezadoPaginaComponent, AvisoComponent, EstadoVacioComponent],
  templateUrl: './tarifas.component.html',
  styleUrl: './tarifas.component.css',
})
export class TarifasComponent implements OnInit {
  private readonly servicio = inject(TarifaService);
  private readonly fb = inject(FormBuilder);
  readonly auth = inject(AuthService);

  readonly planes = PLANES;
  readonly tarifas = signal<Tarifa[]>([]);
  readonly cargando = signal(true);
  readonly error = signal<string | null>(null);
  readonly exito = signal<string | null>(null);
  readonly editandoId = signal<string | null>(null);
  readonly enviando = signal(false);
  readonly cambiandoEstadoId = signal<string | null>(null);
  readonly puedeModificar = computed(() => this.auth.tienePermiso('TARIFA_MODIFICAR'));
  readonly tipos = computed(() =>
    [...new Set(['DOBLE', 'SUITE', ...this.tarifas().map((tarifa) => tarifa.tipoCodigo)])].sort(),
  );
  readonly politicas = computed(() =>
    [...new Set(this.tarifas().map((tarifa) => tarifa.politicaCodigo))].sort(),
  );

  readonly formulario = this.fb.nonNullable.group({
    codigo: ['', [textoRequerido, Validators.maxLength(30)]],
    nombre: ['', [textoRequerido, Validators.maxLength(80)]],
    tipoCodigo: ['DOBLE', textoRequerido],
    politicaCodigo: ['', textoRequerido],
    plan: ['SOLO_HABITACION', Validators.required],
    vigenciaInicio: ['', Validators.required],
    vigenciaFin: ['', Validators.required],
    estanciaMinima: [1, [Validators.required, Validators.min(1)]],
    estanciaMaxima: [0, [Validators.required, Validators.min(0)]],
    cierreLlegadaDias: [0, [Validators.required, Validators.min(0), Validators.max(3650)]],
    cierreSalidaDias: [0, [Validators.required, Validators.min(0), Validators.max(3650)]],
    montoPorNoche: [0, [Validators.required, Validators.min(0.01)]],
    impuestoPorcentaje: [0, [Validators.required, Validators.min(0), Validators.max(100)]],
  }, { validators: coherenciaTarifa });

  ngOnInit(): void {
    this.cargar();
  }

  cargar(mensaje?: string): void {
    this.cargando.set(true);
    this.error.set(null);
    this.servicio.listar().subscribe({
      next: (tarifas) => {
        this.tarifas.set(tarifas);
        this.cargando.set(false);
        if (mensaje) this.exito.set(mensaje);
      },
      error: (error: unknown) => {
        this.error.set(mensajeErrorApi(error, 'No se pudieron consultar las tarifas.'));
        this.cargando.set(false);
      },
    });
  }

  nueva(): void {
    if (!this.puedeModificar() || this.enviando() || this.cargando()) return;
    this.editandoId.set(null);
    this.exito.set(null);
    this.formulario.reset({
      codigo: '',
      nombre: '',
      tipoCodigo: 'DOBLE',
      politicaCodigo: this.politicas()[0] ?? '',
      plan: 'SOLO_HABITACION',
      vigenciaInicio: '',
      vigenciaFin: '',
      estanciaMinima: 1,
      estanciaMaxima: 0,
      cierreLlegadaDias: 0,
      cierreSalidaDias: 0,
      montoPorNoche: 0,
      impuestoPorcentaje: 0,
    });
    this.formulario.markAsPristine();
  }

  editar(tarifa: Tarifa): void {
    if (!this.puedeModificar() || this.enviando() || this.cargando()) return;
    this.error.set(null);
    this.exito.set(null);
    this.servicio.obtener(tarifa.id).subscribe({
      next: (actual) => {
        this.editandoId.set(actual.id);
        this.formulario.reset({
          codigo: actual.codigo,
          nombre: actual.nombre,
          tipoCodigo: actual.tipoCodigo,
          politicaCodigo: actual.politicaCodigo,
          plan: actual.plan,
          vigenciaInicio: actual.vigenciaInicio,
          vigenciaFin: actual.vigenciaFin,
          estanciaMinima: actual.estanciaMinima,
          estanciaMaxima: actual.estanciaMaxima,
          cierreLlegadaDias: actual.cierreLlegadaDias,
          cierreSalidaDias: actual.cierreSalidaDias,
          montoPorNoche: actual.montoPorNoche,
          impuestoPorcentaje: actual.impuestoPorcentaje,
        });
      },
      error: (error: unknown) => this.error.set(mensajeErrorApi(error, 'No se pudo abrir la tarifa.')),
    });
  }

  guardar(): void {
    if (!this.puedeModificar() || this.enviando() || this.cargando()) return;
    if (this.formulario.invalid) {
      this.formulario.markAllAsTouched();
      this.error.set('Revisa los campos marcados antes de guardar.');
      return;
    }

    const valor = this.formulario.getRawValue();
    const solicitud: GuardarTarifa = {
      ...valor,
      codigo: valor.codigo.trim(),
      nombre: valor.nombre.trim(),
      tipoCodigo: valor.tipoCodigo.trim(),
      politicaCodigo: valor.politicaCodigo.trim(),
      estanciaMinima: Number(valor.estanciaMinima),
      estanciaMaxima: Number(valor.estanciaMaxima),
      cierreLlegadaDias: Number(valor.cierreLlegadaDias),
      cierreSalidaDias: Number(valor.cierreSalidaDias),
      montoPorNoche: Number(valor.montoPorNoche),
      impuestoPorcentaje: Number(valor.impuestoPorcentaje),
    };
    const id = this.editandoId();
    this.enviando.set(true);
    this.error.set(null);
    this.exito.set(null);
    const operacion = id ? this.servicio.actualizar(id, solicitud) : this.servicio.crear(solicitud);
    operacion.subscribe({
      next: () => {
        this.enviando.set(false);
        this.editandoId.set(null);
        this.formulario.markAsPristine();
        this.cargar(id ? 'Tarifa actualizada correctamente.' : 'Tarifa creada correctamente.');
      },
      error: (error: unknown) => {
        this.error.set(mensajeErrorApi(error, 'No se pudo guardar la tarifa.'));
        this.enviando.set(false);
      },
    });
  }

  cambiarEstado(tarifa: Tarifa): void {
    if (!this.puedeModificar() || this.cambiandoEstadoId() || this.enviando() || this.cargando()) return;
    this.cambiandoEstadoId.set(tarifa.id);
    this.error.set(null);
    this.exito.set(null);
    this.servicio.cambiarEstado(tarifa.id, !tarifa.activa).subscribe({
      next: () => {
        this.cambiandoEstadoId.set(null);
        this.cargar(tarifa.activa ? 'Tarifa desactivada correctamente.' : 'Tarifa activada correctamente.');
      },
      error: (error: unknown) => {
        this.error.set(mensajeErrorApi(error, 'No se pudo cambiar el estado de la tarifa.'));
        this.cambiandoEstadoId.set(null);
      },
    });
  }

  mostrarError(nombre: keyof typeof this.formulario.controls): boolean {
    const control = this.formulario.controls[nombre];
    return control.invalid && (control.touched || control.dirty);
  }
}
