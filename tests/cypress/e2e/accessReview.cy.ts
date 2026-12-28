import {addUserToGroup, createGroup, createSite, createUser, deleteSite, deleteUser, enableModule, grantRoles} from '@jahia/cypress';
import {checkAccessibility, openPage, openTab, PANEL, randomPassword, readDownload, REVIEW, row} from '../support/page';

const SITE = 'accessReviewSite';
const EDITOR = 'accessrevieweditor';
const GROUP = 'accessreviewgroup';
const PREFIX = 'accessreviewfiller';
const TOKEN = 'accessreviewtoken';
const PAGE_SIZE = 50;
const FILLERS = {NUMBER: String(PAGE_SIZE + 1), PREFIX};

const cleanUp = () => {
    cy.executeGroovy('deleteAccounts.groovy', FILLERS);
    deleteUser(EDITOR);
    deleteSite(SITE);
};

describe('Access review for a server administrator', () => {
    before(() => {
        // An earlier run that was stopped can leave its data
        cleanUp();
        createSite(SITE, {templateSet: 'dx-base-demo-templates', serverName: 'access-review.local', locale: 'en'});
        enableModule('content-reports-react', SITE);
        createUser(EDITOR, randomPassword());
        createGroup(GROUP, false, SITE);
        addUserToGroup(EDITOR, GROUP, SITE);
        grantRoles(`/sites/${SITE}`, ['editor'], EDITOR, 'USER');
        grantRoles(`/sites/${SITE}`, ['reviewer'], GROUP, 'GROUP');
        cy.executeGroovy('createAccounts.groovy', FILLERS);
        cy.executeGroovy('createToken.groovy', {USERNAME: EDITOR, TOKENNAME: TOKEN});
    });

    after(() => {
        cy.logout();
        cleanUp();
    });

    beforeEach(() => {
        // One session for all tests: a license can limit the number of logged-in users
        cy.loginAndStoreSession();
        openPage(SITE);
    });

    it('shows the roles of a user, direct or through a group', () => {
        cy.get(PANEL).find('input').type(EDITOR);
        cy.contains('button', 'Find').click();
        cy.contains(`${PANEL} li button`, EDITOR).click().should('have.attr', 'aria-current', 'true');

        row('editor').should('contain', `/sites/${SITE}`).and('contain', 'Direct').and('contain', 'Granted');
        row('reviewer').should('contain', `/sites/${SITE}/groups/${GROUP}`);
        checkAccessibility();
    });

    it('drops the answer of an older search', () => {
        cy.intercept('POST', '**/modules/graphql', request => {
            if (request.body.variables?.search === 'root') {
                request.alias = 'oldSearch';
                request.on('response', response => {
                    response.setDelay(2500);
                });
            }
        });
        cy.get(PANEL).find('input').type('root');
        cy.contains('button', 'Find').click();
        cy.get(PANEL).find('input').clear();
        cy.get(PANEL).find('input').type(EDITOR);
        cy.contains('button', 'Find').click();
        cy.contains(`${PANEL} li button`, EDITOR).should('be.visible');
        cy.wait('@oldSearch');

        cy.contains(`${PANEL} li button`, '/users/root').should('not.exist');
        cy.contains(`${PANEL} li button`, EDITOR).should('be.visible');
    });

    it('shows a right that Jahia did not create itself', () => {
        cy.executeGroovy('createExternalEntry.groovy', {SITEKEY: SITE, USERNAME: EDITOR});
        openPage(SITE);
        cy.get(PANEL).find('input').type(EDITOR);
        cy.contains('button', 'Find').click();
        cy.contains(`${PANEL} li button`, EDITOR).click();
        row('editor').should('be.visible');
        // The server does not read the entries twice in a few seconds
        cy.wait(5000);
        cy.contains('button', 'Read again').click();

        row('editor/handmade-access').should('contain', `/sites/${SITE}`);
    });

    it('shows who has a role', () => {
        openTab('By role');
        cy.contains('caption', 'Full administrator').should('be.visible');
        row('/users/root').should('contain', '/groups/administrators');
        cy.get(PANEL).find('select').select('reviewer');

        cy.contains('caption', 'reviewer').should('be.visible');
        row(EDITOR).should('contain', `/sites/${SITE}/groups/${GROUP}`);
        checkAccessibility();
    });

    it('shows the API tokens and exports them without their secret', () => {
        openTab('API tokens');
        row(TOKEN).should('contain', 'Never expires').and('contain', EDITOR);
        checkAccessibility();
        cy.contains('button', 'Export').click();

        readDownload('api-tokens').then((csv: string) => {
            const lines = csv.split('\n');
            expect(lines[0]).to.equal('owner,name,state,to review,created,expires,scopes,owner locked');
            const token = lines.filter(line => line.includes(`,${TOKEN},ACTIVE,NO_EXPIRATION,`));
            expect(token).to.have.length(1);
            expect(token[0].split(',')).to.have.length(8);
        });
    });

    it('shows all accounts page by page and exports all lines', () => {
        openTab('Unused accounts');
        cy.contains(PANEL, 'Logins are recorded since').should('be.visible');
        cy.get(PANEL).find('input[type="checkbox"]').uncheck();
        cy.contains('button', 'Apply').click();
        cy.contains('[role="status"]', `Lines 1 to ${PAGE_SIZE} of`).should('be.visible');
        cy.get(`${PANEL} tbody tr`).should('have.length', PAGE_SIZE);
        checkAccessibility();
        cy.get(`${PANEL} tbody tr th`).first().invoke('text').then(first => {
            cy.contains('button', 'Next page').click();
            cy.contains('[role="status"]', `Lines ${PAGE_SIZE + 1} to`).should('be.visible');
            cy.contains(`${PANEL} tbody th`, new RegExp(`^${first}$`)).should('not.exist');
            cy.contains('button', 'Previous page').click();
            cy.contains('[role="status"]', `Lines 1 to ${PAGE_SIZE} of`).should('be.visible');
            cy.get(`${PANEL} tbody tr th`).first().should('have.text', first);
        });
        cy.contains('button', 'Previous page').should('have.attr', 'aria-disabled', 'true');
        cy.contains('button', 'Export').click();

        readDownload('accounts').then((csv: string) => {
            const fillers = csv.split('\n').filter(line => line.includes(PREFIX));
            expect(fillers).to.have.length(PAGE_SIZE + 1);
        });
    });
});
