import { test } from 'node:test';
import assert from 'node:assert/strict';
import { evaluar } from '../radar.mjs';

const b = { precioMin: 100, precioMax: 300 };
const item = (amount, title = 'PS5 digital', extra = {}) => ({ title, price: { amount }, ...extra });
const hist = Array(10).fill(400);

test('descarta precio absurdo o ausente', () => {
  assert.equal(evaluar(b, item(5), hist).tipo, 'descartado');
  assert.equal(evaluar(b, { title: 'x' }, hist).tipo, 'descartado');
});
test('descarta anuncios trampa', () => {
  assert.equal(evaluar(b, item(150, 'PS5 solo caja'), hist).motivo, 'anuncio trampa');
  assert.equal(evaluar(b, item(150, 'PS5 no enciende'), hist).motivo, 'anuncio trampa');
});
test('descarta reservados', () => {
  assert.equal(evaluar(b, item(150, 'PS5', { reserved: { flag: true } }), hist).motivo, 'reservado');
});
test('chollo con historial suficiente', () => {
  const r = evaluar(b, item(250), hist);
  assert.equal(r.tipo, 'chollo');
  assert.equal(r.ahorro, 38);
});
test('sin historial suficiente avisa por estar bajo el máximo', () => {
  assert.equal(evaluar(b, item(250), [400, 400]).tipo, 'bajo-max');
});
test('por encima del máximo es normal', () => {
  assert.equal(evaluar(b, item(350), hist).tipo, 'normal');
});
test('precio cercano a la referencia es normal', () => {
  assert.equal(evaluar(b, item(290), Array(10).fill(300)).tipo, 'normal');
});
