use markdown::Constructs;

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum MarkdownError {
    #[error("Failed to parse markdown input")]
    ParseError,
    #[error("Failed to serialize AST to JSON")]
    SerializeError,
}

#[uniffi::export]
fn markdown_core_parse_to_mdast_json(input: String) -> Result<String, MarkdownError> {
    use markdown::to_mdast;

    let mut options = markdown::ParseOptions::default();
    options.constructs = Constructs {
        math_flow: true,
        math_text: true,
        ..Constructs::gfm()
    };

    let options = &options;
    let mdast = to_mdast(&input, options).map_err(|_| MarkdownError::ParseError)?;
    let json = serde_json::to_string(&mdast).map_err(|_| MarkdownError::SerializeError)?;
    Ok(json)
}

/// This exports this Rust type to the Kotlin side.
#[derive(uniffi::Object)]
struct Greeter {
    greeting: String
}

#[uniffi::export]
impl Greeter {
    /// Define a constructor to be used on the Kotlin side.
    #[uniffi::constructor]
    fn new(greeting: String) -> Self {
        Self { greeting }
    }

    /// Define a method to be used on the Kotlin side.
    fn greet(&self, name: String) -> String {
        format!("{}, {name}!", self.greeting)
    }
}

uniffi::setup_scaffolding!();
