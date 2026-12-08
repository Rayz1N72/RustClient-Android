//! ClickGUI state: open flag, selected category and search query.
//!
//! The Android layer renders whatever `filtered()` returns, so search and
//! category behaviour is identical in every screen that opens the GUI.

use crate::model::{Category, ModuleDef};
use serde::Serialize;

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct ClickGuiState {
    pub open: bool,
    pub category: Option<Category>,
    pub query: String,
}

impl Default for ClickGuiState {
    fn default() -> Self {
        Self {
            open: false,
            category: Some(Category::Hud),
            query: String::new(),
        }
    }
}

impl ClickGuiState {
    pub fn set_open(&mut self, open: bool) {
        self.open = open;
    }

    pub fn set_category(&mut self, category: Option<Category>) {
        self.category = category;
    }

    pub fn set_query(&mut self, query: impl Into<String>) {
        self.query = query.into().trim().chars().take(48).collect();
    }

    /// Modules visible for the current category and query.
    pub fn filtered<'a>(&self, catalog: &'a [ModuleDef]) -> Vec<&'a ModuleDef> {
        let query = self.query.to_ascii_lowercase();
        catalog
            .iter()
            .filter(|module| {
                self.category
                    .is_none_or(|category| module.category == category)
            })
            .filter(|module| {
                query.is_empty()
                    || module.name.to_ascii_lowercase().contains(&query)
                    || module.id.contains(&query)
                    || module.description.to_ascii_lowercase().contains(&query)
            })
            .collect()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::registry::module_catalog;

    #[test]
    fn default_category_is_hud() {
        let state = ClickGuiState::default();
        assert_eq!(state.category, Some(Category::Hud));
        assert!(!state.open);
    }

    #[test]
    fn category_filter_limits_results() {
        let catalog = module_catalog();
        let mut state = ClickGuiState::default();
        state.set_category(Some(Category::Movement));
        let visible = state.filtered(&catalog);
        assert!(!visible.is_empty());
        assert!(visible.iter().all(|m| m.category == Category::Movement));
    }

    #[test]
    fn search_is_case_insensitive_and_matches_description() {
        let catalog = module_catalog();
        let mut state = ClickGuiState {
            category: None,
            ..Default::default()
        };
        state.set_query("frame rate");
        let visible = state.filtered(&catalog);
        assert!(visible.iter().any(|module| module.id == "fps"));
        assert!(visible.iter().any(|module| module.id == "fps_unlocker"));
        state.set_query("ZOOM");
        assert_eq!(state.filtered(&catalog)[0].id, "zoom");
    }

    #[test]
    fn blank_query_returns_whole_category() {
        let catalog = module_catalog();
        let mut state = ClickGuiState::default();
        state.set_query("   ");
        let visible = state.filtered(&catalog);
        assert_eq!(
            visible.len(),
            catalog
                .iter()
                .filter(|m| m.category == Category::Hud)
                .count()
        );
    }

    #[test]
    fn query_is_trimmed_and_bounded() {
        let mut state = ClickGuiState::default();
        state.set_query("   aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa   ");
        assert!(state.query.len() <= 48);
        assert!(!state.query.starts_with(' '));
    }
}
