// Generated from the packaged template by carbonio-message-dispatcher-setup and, in the sidecar image,
// at container start: local edits to this file are overwritten.
// To change the values, set them in /etc/zextras/service-discover/carbonio-message-dispatcher-auth.env
// (KEY=value lines; in the sidecar image, container environment variables).
// Invalid values fall back to the defaults printed at the end of carbonio-message-dispatcher-setup.

{{ $duration := "^([0-9]+(ns|us|ms|s|m|h))+$" -}}
{{ $check_timeout := "1s" }}{{ if env "CHECK_TIMEOUT" | regexMatch $duration }}{{ $check_timeout = env "CHECK_TIMEOUT" }}{{ end -}}
{{ $check_interval := "5s" }}{{ if env "CHECK_INTERVAL" | regexMatch $duration }}{{ $check_interval = env "CHECK_INTERVAL" }}{{ end -}}
services {
  check {
    http     = "http://127.78.0.23:10000/health/ready"
    method   = "GET"
    timeout  = "{{ $check_timeout }}"
    interval = "{{ $check_interval }}"
  }

  connect {
    sidecar_service {
      proxy {
        local_service_address = "127.78.0.23"
        upstreams = [
          {
            destination_name   = "carbonio-user-management"
            local_bind_address = "127.78.0.23"
            local_bind_port    = 20000
          },
          {
            destination_name   = "carbonio-message-dispatcher-db"
            local_bind_address = "127.78.0.23"
            local_bind_port    = 20001
          }
        ]
      }
    }
  }

  name = "carbonio-message-dispatcher-auth"
  port = 10000
}
