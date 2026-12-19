#!/bin/sh
cd "$(dirname "$0")" || exit 1
python3 iniciar.py "$@" || { printf '\nPulsa Intro para cerrar la ventana.'; read -r cerrar; }
