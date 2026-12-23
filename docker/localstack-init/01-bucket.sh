#!/bin/sh
# Crea el bucket donde los aliados dejan los CSV (LocalStack ejecuta esto al estar listo).
awslocal s3 mb s3://envios-cordela
touch /tmp/init-done
