//! Import worker for the tasks app (D3). Started by the host with `--kt-import-worker`.
fn main() {
    // the app's own readers run on the merged document too (T2-3)
    kt_engine::sandbox::worker_main_with(|d| {
        let _ = kt_tasks::tasks(d);
        let _ = kt_tasks::normalized(d);
        // and the journal's (second-pass Sobres audit S3-9 b)
        let v = kt_tasks::entries::entries(d);
        let _ = kt_tasks::entries::search(&v, "a", "", 0);
        let _ = kt_tasks::entries::export_markdown(&v);
    });
}
