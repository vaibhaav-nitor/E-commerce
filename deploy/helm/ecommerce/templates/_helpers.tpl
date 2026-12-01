{{- define "ecommerce.selectorLabels" -}}
app.kubernetes.io/name: {{ .name }}
app.kubernetes.io/instance: {{ .root.Release.Name }}
{{- end -}}

{{- define "ecommerce.labels" -}}
{{ include "ecommerce.selectorLabels" . }}
app.kubernetes.io/part-of: ecommerce
app.kubernetes.io/managed-by: {{ .root.Release.Service }}
helm.sh/chart: {{ .root.Chart.Name }}-{{ .root.Chart.Version }}
{{- end -}}

{{- define "ecommerce.secretName" -}}
{{- .Values.secrets.existingSecret | default "ecommerce-secrets" -}}
{{- end -}}

{{/* Image of one of our own components. Call with (dict "root" $ "name" "user-service"). */}}
{{- define "ecommerce.image" -}}
{{- $image := .root.Values.image -}}
{{- if contains "<" $image.registry -}}
{{- fail "Set image.registry to your registry, for example myregistry.azurecr.io" -}}
{{- end -}}
{{- with $image.registry }}{{ . }}/{{ end }}{{ $image.repository }}/{{ .name }}:{{ $image.tag }}
{{- end -}}

{{/* Environment variable read from the secret. (dict "root" $ "env" "X" "key" "y") */}}
{{- define "ecommerce.secretEnv" -}}
- name: {{ .env }}
  valueFrom:
    secretKeyRef:
      name: {{ include "ecommerce.secretName" .root }}
      key: {{ .key }}
{{- end -}}

{{- define "ecommerce.databaseHost" -}}
{{- if .Values.postgres.enabled -}}
postgres
{{- else -}}
{{- required "externalDatabase.host is required when postgres.enabled is false" .Values.externalDatabase.host -}}
{{- end -}}
{{- end -}}

{{- define "ecommerce.databasePort" -}}
{{- if .Values.postgres.enabled }}5432{{ else }}{{ .Values.externalDatabase.port }}{{ end -}}
{{- end -}}

{{- define "ecommerce.jdbcUrl" -}}
jdbc:postgresql://{{ include "ecommerce.databaseHost" .root }}:{{ include "ecommerce.databasePort" .root }}/{{ .database }}
{{- if not .root.Values.postgres.enabled }}{{ .root.Values.externalDatabase.jdbcParameters }}{{ end -}}
{{- end -}}

{{/* Pod settings shared by every workload. */}}
{{- define "ecommerce.podDefaults" -}}
# Kubernetes would otherwise inject variables such as KAFKA_PORT and REDIS_PORT for each
# Service. Kafka reads every KAFKA_* variable as configuration, and REDIS_PORT would be wrong.
enableServiceLinks: false
automountServiceAccountToken: false
{{- with .Values.imagePullSecrets }}
imagePullSecrets:
  {{- toYaml . | nindent 2 }}
{{- end }}
{{- end -}}

{{- define "ecommerce.containerSecurity" -}}
allowPrivilegeEscalation: false
capabilities:
  drop: [ALL]
{{- end -}}
