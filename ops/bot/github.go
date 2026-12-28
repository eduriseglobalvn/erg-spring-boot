package main

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strings"
	"sync"
	"time"
)

// GH writes to GitHub for the task commands: assign an issue, add it to the org Project (v2) and set its Status.
type GH struct {
	api, token, org string
	project         int
	statusField     string
	http            *http.Client

	mu   sync.Mutex
	meta *projMeta
}

type projMeta struct {
	id, fieldID string
	options     map[string]string // normalized option name → option id
	names       []string          // option names as written in the Project
}

type ghIssue struct {
	NodeID    string `json:"node_id"`
	Number    int    `json:"number"`
	Title     string `json:"title"`
	HTMLURL   string `json:"html_url"`
	Assignees []struct {
		Login string `json:"login"`
	} `json:"assignees"`
}

func (i *ghIssue) assigned(login string) bool {
	for _, a := range i.Assignees {
		if strings.EqualFold(a.Login, login) {
			return true
		}
	}
	return false
}

func NewGH(cfg Config) *GH {
	return &GH{api: strings.TrimRight(cfg.GitHubAPI, "/"), token: cfg.GitHubToken, org: cfg.GitHubOrg,
		project: cfg.GitHubProject, statusField: cfg.GitHubStatusField, http: &http.Client{Timeout: 20 * time.Second}}
}

func (g *GH) send(ctx context.Context, method, path string, body, out any) error {
	var rd io.Reader
	if body != nil {
		raw, err := json.Marshal(body)
		if err != nil {
			return err
		}
		rd = bytes.NewReader(raw)
	}
	req, err := http.NewRequestWithContext(ctx, method, g.api+path, rd)
	if err != nil {
		return err
	}
	req.Header.Set("Authorization", "Bearer "+g.token)
	req.Header.Set("Accept", "application/vnd.github+json")
	req.Header.Set("X-GitHub-Api-Version", "2022-11-28")
	req.Header.Set("Content-Type", "application/json")
	resp, err := g.http.Do(req)
	if err != nil {
		return fmt.Errorf("github: %v", err)
	}
	defer resp.Body.Close()
	raw, _ := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if resp.StatusCode >= 300 {
		var e struct {
			Message string `json:"message"`
		}
		_ = json.Unmarshal(raw, &e)
		return fmt.Errorf("github %s %s: HTTP %d %s", method, path, resp.StatusCode, e.Message)
	}
	if out != nil {
		return json.Unmarshal(raw, out)
	}
	return nil
}

func (g *GH) graphql(ctx context.Context, query string, vars map[string]any, out any) error {
	var env struct {
		Data   json.RawMessage `json:"data"`
		Errors []struct {
			Message string `json:"message"`
		} `json:"errors"`
	}
	if err := g.send(ctx, http.MethodPost, "/graphql", map[string]any{"query": query, "variables": vars}, &env); err != nil {
		return err
	}
	if len(env.Errors) > 0 {
		return fmt.Errorf("github graphql: %s", env.Errors[0].Message)
	}
	return json.Unmarshal(env.Data, out)
}

func normStatus(s string) string { return strings.ToLower(strings.Join(strings.Fields(s), "")) }

// projectMeta reads the Project id, its Status field and the field's options once; options rarely change,
// and a name that is not found forces a fresh read.
func (g *GH) projectMeta(ctx context.Context, fresh bool) (*projMeta, error) {
	g.mu.Lock()
	defer g.mu.Unlock()
	if g.meta != nil && !fresh {
		return g.meta, nil
	}
	var out struct {
		Organization struct {
			ProjectV2 *struct {
				ID    string `json:"id"`
				Field *struct {
					ID      string `json:"id"`
					Options []struct {
						ID   string `json:"id"`
						Name string `json:"name"`
					} `json:"options"`
				} `json:"field"`
			} `json:"projectV2"`
		} `json:"organization"`
	}
	err := g.graphql(ctx, `query($org:String!,$n:Int!,$f:String!){organization(login:$org){projectV2(number:$n){id
		field(name:$f){... on ProjectV2SingleSelectField{id options{id name}}}}}}`,
		map[string]any{"org": g.org, "n": g.project, "f": g.statusField}, &out)
	if err != nil {
		return nil, err
	}
	p := out.Organization.ProjectV2
	if p == nil {
		return nil, fmt.Errorf("không thấy Project số %d của %s", g.project, g.org)
	}
	m := &projMeta{id: p.ID, options: map[string]string{}}
	if p.Field != nil {
		m.fieldID = p.Field.ID
		for _, o := range p.Field.Options {
			m.options[normStatus(o.Name)] = o.ID
			m.names = append(m.names, o.Name)
		}
	}
	g.meta = m
	return m, nil
}

func (g *GH) Issue(ctx context.Context, repo string, n int) (*ghIssue, error) {
	var i ghIssue
	return &i, g.send(ctx, http.MethodGet, fmt.Sprintf("/repos/%s/%s/issues/%d", g.org, repo, n), nil, &i)
}

// Assign adds login to the issue's assignees. GitHub answers 201 even when it ignores a login that cannot be
// assigned, so the reply is checked.
func (g *GH) Assign(ctx context.Context, repo string, n int, login string) (*ghIssue, error) {
	var i ghIssue
	if err := g.send(ctx, http.MethodPost, fmt.Sprintf("/repos/%s/%s/issues/%d/assignees", g.org, repo, n),
		map[string]any{"assignees": []string{login}}, &i); err != nil {
		return nil, err
	}
	if !i.assigned(login) {
		return nil, fmt.Errorf("GitHub không nhận @%s làm người được giao (chưa có quyền vào repo %s?)", login, repo)
	}
	return &i, nil
}

// Open lists the open issues assigned to login in one repo (pull requests included, as GitHub returns them).
func (g *GH) Open(ctx context.Context, repo, login string) ([]ghIssue, error) {
	var list []ghIssue
	return list, g.send(ctx, http.MethodGet, fmt.Sprintf("/repos/%s/%s/issues?state=open&per_page=30&assignee=%s",
		g.org, repo, url.QueryEscape(login)), nil, &list)
}

func (g *GH) Create(ctx context.Context, repo, title, login string) (*ghIssue, error) {
	var i ghIssue
	if err := g.send(ctx, http.MethodPost, fmt.Sprintf("/repos/%s/%s/issues", g.org, repo),
		map[string]any{"title": title, "assignees": []string{login}}, &i); err != nil {
		return nil, err
	}
	if !i.assigned(login) {
		return &i, fmt.Errorf("đã tạo #%d nhưng GitHub không nhận @%s làm người được giao", i.Number, login)
	}
	return &i, nil
}

// Private tells whether only invited people can read a repository.
func (g *GH) Private(ctx context.Context, repo string) (bool, error) {
	var r struct {
		Private bool `json:"private"`
	}
	return r.Private, g.send(ctx, http.MethodGet, fmt.Sprintf("/repos/%s/%s", g.org, repo), nil, &r)
}

// Report creates an unassigned issue for a bug a teacher described.
func (g *GH) Report(ctx context.Context, repo, title, body string) (*ghIssue, error) {
	var i ghIssue
	if err := g.send(ctx, http.MethodPost, fmt.Sprintf("/repos/%s/%s/issues", g.org, repo),
		map[string]any{"title": title, "body": body, "labels": []string{"type:bug", "gv-bao-loi"}}, &i); err != nil {
		return nil, err
	}
	return &i, nil
}

// AddToProject puts the issue on the Project; adding one that is already there returns the existing item.
func (g *GH) AddToProject(ctx context.Context, contentID string) (string, error) {
	m, err := g.projectMeta(ctx, false)
	if err != nil {
		return "", err
	}
	var out struct {
		Add struct {
			Item struct {
				ID string `json:"id"`
			} `json:"item"`
		} `json:"addProjectV2ItemById"`
	}
	err = g.graphql(ctx, `mutation($p:ID!,$c:ID!){addProjectV2ItemById(input:{projectId:$p,contentId:$c}){item{id}}}`,
		map[string]any{"p": m.id, "c": contentID}, &out)
	return out.Add.Item.ID, err
}

// SetStatus sets the Status column, matching the name without case or spaces; it returns the name as the Project writes it.
func (g *GH) SetStatus(ctx context.Context, itemID, status string) (string, error) {
	m, err := g.projectMeta(ctx, false)
	if err != nil {
		return "", err
	}
	opt, ok := m.options[normStatus(status)]
	if !ok {
		if m, err = g.projectMeta(ctx, true); err != nil {
			return "", err
		}
		if opt, ok = m.options[normStatus(status)]; !ok {
			return "", fmt.Errorf("Project không có Status %q. Có: %s", status, strings.Join(m.names, ", "))
		}
	}
	if m.fieldID == "" {
		return "", fmt.Errorf("Project không có cột %q dạng chọn một", g.statusField)
	}
	var out json.RawMessage
	err = g.graphql(ctx, `mutation($p:ID!,$i:ID!,$f:ID!,$o:String!){updateProjectV2ItemFieldValue(input:{projectId:$p,
		itemId:$i,fieldId:$f,value:{singleSelectOptionId:$o}}){projectV2Item{id}}}`,
		map[string]any{"p": m.id, "i": itemID, "f": m.fieldID, "o": opt}, &out)
	for _, n := range m.names {
		if normStatus(n) == normStatus(status) {
			status = n
		}
	}
	return status, err
}

// ghItem is what a notification shows about an issue or pull request.
type ghItem struct {
	Repo, Title, URL string
	Number           int
	Assignees        []string
}

// Item looks up an issue or pull request by node id, for Project events, which carry only the id.
func (g *GH) Item(ctx context.Context, nodeID string) (*ghItem, error) {
	type content struct {
		Number     int    `json:"number"`
		Title      string `json:"title"`
		URL        string `json:"url"`
		Repository struct {
			Name string `json:"name"`
		} `json:"repository"`
		Assignees struct {
			Nodes []struct {
				Login string `json:"login"`
			} `json:"nodes"`
		} `json:"assignees"`
	}
	var out struct {
		Node *content `json:"node"`
	}
	err := g.graphql(ctx, `query($id:ID!){node(id:$id){
		... on Issue{number title url repository{name} assignees(first:5){nodes{login}}}
		... on PullRequest{number title url repository{name} assignees(first:5){nodes{login}}}}}`,
		map[string]any{"id": nodeID}, &out)
	if err != nil {
		return nil, err
	}
	if out.Node == nil || out.Node.Number == 0 {
		return nil, nil // a draft item or something else that is not an issue
	}
	it := &ghItem{Repo: out.Node.Repository.Name, Title: out.Node.Title, URL: out.Node.URL, Number: out.Node.Number}
	for _, a := range out.Node.Assignees.Nodes {
		it.Assignees = append(it.Assignees, a.Login)
	}
	return it, nil
}
